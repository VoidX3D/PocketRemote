# PocketRemote Server Lab — design proposal

**Status: design/documentation only.** The current UI cannot create servers, manage containers, or control virtual machines.

## Intended capabilities

- Inventory local services, containers, VMs, health, uptime, CPU/RAM/disk use.
- Deploy reviewed templates: static web server, reverse proxy, small API, PostgreSQL for local development, and a private test service.
- Create/stop/restart/rebuild workloads with visible status and confirmation.
- Set per-project CPU, memory, disk, port, and restart limits.
- Show logs and health checks with secrets redacted.
- Back up and restore named volumes with confirmation and verification.
- Import/export declarative project definitions.
- Provide separate roles: Viewer, Operator, Administrator.
- Audit changes and support immediate disable/revoke.

## Proposed deployment flow

1. Choose a reviewed template from a local catalog.
2. Inspect the rendered Compose file and exposed ports.
3. Set a project name and resource limits.
4. Validate the schema and reject dangerous settings by default.
5. Show a summary of images, ports, mounts, capabilities, and persistent volumes.
6. Require an explicit user confirmation.
7. Have a local agent invoke the Docker/libvirt provider through fixed operation types.
8. Report the result and store an audit event.

## Initial deny-by-default policy

Reject templates using `privileged`, `pid: host`, `network_mode: host`, `/` or sensitive host mounts, `/var/run/docker.sock`, unapproved devices, added Linux capabilities, or host namespace sharing. Do not allow user-provided shell scripts to run on the host. A separately isolated build runner could be considered later, with no host credentials and strict quotas.

## MVP phases

1. Read-only discovery and health display.
2. Manual launch of reviewed Compose templates.
3. Stop/restart and logs for known project IDs.
4. Resource quotas, audit log, and scoped backups.
5. libvirt VM inventory and lifecycle management.
6. Multi-host agents over mutually authenticated TLS.

## Explicit non-goals

- An unrestricted browser terminal.
- Running arbitrary commands on the host from a phone.
- Automatically exposing services to the internet.
- Giving every paired device administrator privileges.
