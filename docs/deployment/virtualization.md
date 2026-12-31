# Virtualization and lab-server patterns

PocketRemote currently controls a desktop session; it is **not** a hypervisor manager and cannot create/start/stop VMs by itself. This guide describes sensible ways to use it alongside a home lab without adding a dangerous generic command endpoint.

## Option A: Run PocketRemote on the laptop host
Best for controlling the laptop's existing desktop. Install dependencies in a virtual environment and use the optional systemd user service. This avoids passing the host desktop socket into a container.

## Option B: Run it inside a Linux VM
Install a supported Linux desktop in the VM and run PocketRemote inside that VM. The remote session then controls the VM's desktop, not the physical host. Use the hypervisor console to recover if networking or the app fails. Give the VM a private bridged or NAT network as appropriate, and snapshot it before experiments.

## Option C: Docker/Podman application container
Use the included Compose file for reproducible packaging. The default container is deliberately restrictive and does not automatically access the host display. Display passthrough changes the threat model; review `docker.md` before configuring it.

## Option D: Dedicated home-lab server
Separate services by purpose: reverse proxy/VPN, monitoring, application containers, and storage. Use non-root accounts, private networks, named volumes for service data, and tested backups. Do not expose hypervisor admin panels to the public internet.

## Future server-maker roadmap
A safe server-maker module could eventually provide:
- Read-only inventory of configured endpoints and health checks.
- Compose-template catalog with pinned images and documented ports/volumes.
- Configuration validation before deployment.
- Explicit preview of resource use and host mounts.
- Approval step before starting/stopping a service.
- Per-service logs and health status, with secrets redacted.
- Backup/restore plans and rollback guidance.

It should not mount the Docker socket into the web app or offer arbitrary terminal execution. VM lifecycle control should be a separate, narrowly scoped adapter with its own authentication and audit trail.
