"""Read-only, bounded local network diagnostics; never changes network configuration."""
import json
import shutil
import subprocess
from pathlib import Path


def get_network_info() -> dict:
    nameservers = []
    try:
        for line in Path("/etc/resolv.conf").read_text(encoding="utf-8", errors="ignore").splitlines():
            parts = line.strip().split()
            if len(parts) == 2 and parts[0] == "nameserver":
                nameservers.append(parts[1])
    except OSError:
        pass
    result = {"dns_nameservers": nameservers[:8], "tailscale": {"installed": bool(shutil.which("tailscale")), "state": "unknown"},
              "docker": {"installed": bool(shutil.which("docker"))}, "network_tools": {"ip": bool(shutil.which("ip"))}}
    binary = shutil.which("tailscale")
    if binary:
        try:
            completed = subprocess.run([binary, "status", "--json"], capture_output=True, text=True, timeout=2, check=False)
            if completed.returncode == 0:
                data = json.loads(completed.stdout)
                result["tailscale"]["state"] = str(data.get("BackendState", "unknown"))[:40]
                result["tailscale"]["self"] = str((data.get("Self") or {}).get("DNSName", ""))[:160].rstrip(".")
                peers = data.get("Peer") or {}
                result["tailscale"]["peer_count"] = len(peers) if isinstance(peers, dict) else 0
            else:
                result["tailscale"]["state"] = "not-connected-or-unavailable"
        except (subprocess.TimeoutExpired, OSError, json.JSONDecodeError):
            result["tailscale"]["state"] = "unavailable"
    return result
