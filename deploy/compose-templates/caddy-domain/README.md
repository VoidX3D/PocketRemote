# Optional HTTPS domain portal

Use this only for a domain you control. A public reverse proxy makes the remote desktop reachable from the internet, so the application PIN remains mandatory and should be long and unique. Prefer Tailscale for personal access; for a public domain, put an identity-aware access gateway (for example Cloudflare Access) in front of this proxy as an additional layer. Do not expose port 8765 directly.

1. Point the domain's DNS A/AAAA records at the server and ensure TCP 80/443 reach it.
2. Ensure PocketRemote listens on the host's loopback address at port 8765. The included Compose file uses Linux host networking so the proxy can reach loopback without exposing the app port to the LAN.
3. Copy `Caddyfile.example` to `Caddyfile` and replace `remote.example.com` with your domain.
4. Run `docker compose up -d` from this directory. Caddy manages HTTPS certificates.
5. Verify `https://your-domain.example/api/health`, then sign in through the portal.

This example uses Linux host networking; Docker Desktop on macOS/Windows needs a different upstream address and network configuration. Do not configure a public DNS record for a machine you do not administer. Review firewall rules before deployment.
