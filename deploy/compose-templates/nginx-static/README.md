# Local static web server template

This is a minimal, localhost-only Docker Compose example for learning server lifecycle basics. It does not integrate with the PocketRemote UI.

```bash
docker compose config
docker compose up -d
docker compose ps
docker compose logs --tail=50
docker compose down
```

Visit `http://127.0.0.1:8088`. The example uses a read-only root filesystem, drops Linux capabilities, enables `no-new-privileges`, and binds only to localhost. Review the image tag and update it deliberately before long-term use.
