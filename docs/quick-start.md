# Quick start (Ubuntu desktop)

PocketRemote is a self-hosted remote desktop controller for a computer you own or are authorized to administer. Linux X11 is the intended desktop backend; Wayland support is not guaranteed.

## 1. Install prerequisites

```bash
sudo apt update
sudo apt install -y build-essential libx11-6 libxtst6 libxcb1 python3
# Install stable Rust from https://rustup.rs if cargo is not already available
```

## 2. Install the app

```bash
git clone https://github.com/VoidX3D/PocketRemote.git
cd PocketRemote
bash scripts/bootstrap.sh
```

Edit `.env` and set `POCKETREMOTE_PIN` to a long unique secret. Keep `.env` private. Start with `POCKETREMOTE_HOST=127.0.0.1` and run:

```bash
./rust/target/release/pocketremote
```

Open `http://127.0.0.1:8765`. To use a phone on the same trusted Wi-Fi, change the bind address to `0.0.0.0`, restart, and open `http://<laptop-LAN-IP>:8765` on the phone. HTTP on a LAN does not encrypt traffic; prefer a private VPN or protected HTTPS for sensitive use.

## Pair a second device

Open the host's browser session, sign in as host administrator, generate a quick pairing code, and enter it on the second device. Codes are short-lived and single-use. Treat a pairing code like a password and only share it with the device you intend to authorize.

## Verify the service

```bash
curl http://127.0.0.1:8765/api/health
cargo test --manifest-path rust/Cargo.toml
python3 -m pytest -q   # optional Python reference tests
```

The health endpoint is a basic liveness check, not proof that screen capture/input work. Test from a real interactive X11 desktop before relying on it.
