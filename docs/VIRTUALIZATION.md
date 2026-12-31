# Virtualization and container options

## Docker / Compose

Best for packaging web applications and services with repeatable configuration. Compose defines services, networks, volumes, ports, and health checks. It is not a full virtual machine: containers share the host kernel.

## KVM + libvirt

Best for full virtual machines on Linux. On Ubuntu, install `qemu-kvm`, `libvirt-daemon-system`, and `virt-manager` from the distribution repositories, then follow Ubuntu's current virtualization guide. Confirm CPU virtualization support in firmware and verify that the current user has the appropriate libvirt access. VMs provide a separate guest kernel and are heavier than containers.

## LXC/LXD

System containers are useful for lightweight Linux environments and homelab services. They share the host kernel and are not identical to full VMs. Review the current upstream installation and security guidance before enabling remote management.

## Recommended homelab layout

- **PocketRemote desktop host:** runs as a normal desktop user, with no Docker socket mounted.
- **Server host or VM:** runs Docker/Compose or libvirt workloads separately.
- **Management network:** private VPN only; do not publish admin ports directly.
- **Backups:** store configuration and encrypted backups separately from the machine being managed.

## Resource planning

Start with one small test service, monitor actual usage, and set explicit memory/CPU/disk limits. Keep headroom for the OS. Avoid running a VM and several large containers simultaneously on low-memory machines. Do not assume a container memory limit is a backup or security boundary.

## Safe lab exercise

The repository includes a minimal static Nginx example under `deploy/compose-templates/nginx-static`. It binds only to localhost and has no privileged mode, host filesystem mounts, or Docker socket. Use it to learn the Compose lifecycle before adding persistent or network-facing services.
