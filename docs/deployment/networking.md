# Networking, DNS and Tailscale

PocketRemote does not need router port-forwarding. Start with localhost, then choose one access path deliberately.

## Same trusted Wi-Fi

1. Set `POCKETREMOTE_HOST=0.0.0.0` in `.env` and restart the service.
2. Run `python scripts/doctor.py` to see detected LAN addresses and optional tools.
3. Open `http://<laptop-LAN-IP>:8765` on your phone. Plain HTTP is suitable only for a trusted test LAN; it does not encrypt credentials, screen images, or input.
4. Restrict the host firewall to your trusted subnet where possible.

## Tailscale

1. Install Tailscale separately on the laptop and phone using the official instructions for each OS.
2. Sign both devices into the same tailnet and confirm that the devices are online.
3. Leave router port-forwarding disabled. Use the laptop's Tailscale IP or MagicDNS name in the phone browser.
4. Keep PocketRemote's PIN and pairing controls enabled. Review tailnet ACLs and device approvals.
5. `/api/network` gives the authenticated host administrator a read-only summary of DNS nameservers, Tailscale state, and optional tools. It does not change DNS or Tailscale settings.

## DNS and Wi-Fi scope

PocketRemote can report the OS resolver entries in `/etc/resolv.conf` on Linux. It is not a packet sniffer, Wi-Fi password extractor, router admin console, or browser-history reader. DNS resolver addresses do not reveal a complete browsing history. For a network you own, use your router's documented client/DNS logging or a DNS resolver such as Pi-hole/AdGuard Home with transparent disclosure and appropriate retention.

## Automated setup

Run `bash scripts/bootstrap.sh` to create a Python virtual environment, install the declared dependencies, and create a random PIN if `.env` does not exist. It preserves an existing `.env`. Then run `python scripts/doctor.py` for read-only checks. The doctor never installs packages or modifies networking.

Do not expose the raw PocketRemote port to the public internet. For remote access use a private overlay VPN or a properly authenticated HTTPS gateway.
