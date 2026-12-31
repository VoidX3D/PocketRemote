#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if ! command -v cargo >/dev/null 2>&1; then
  echo "Rust/Cargo is required. Install the stable toolchain from https://rustup.rs and re-run." >&2
  exit 1
fi
if ! command -v python3 >/dev/null 2>&1; then
  echo "Python 3 is required to generate the initial PIN." >&2
  exit 1
fi
cargo build --release --manifest-path rust/Cargo.toml
if [[ ! -f .env ]]; then
  cp .env.example .env
  python3 - <<'PY'
from pathlib import Path
import secrets
p = Path('.env')
s = p.read_text()
s = s.replace('replace-this-with-a-long-random-secret', secrets.token_urlsafe(24))
p.write_text(s)
p.chmod(0o600)
print('Created .env with a random PIN and owner-only file permissions.')
PY
else
  echo "Existing .env preserved; no settings overwritten."
fi
printf '\nSetup complete. Run: ./rust/target/release/pocketremote\n'
printf 'Read-only diagnostics: python3 scripts/doctor.py\n'
