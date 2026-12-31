#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if ! command -v python3 >/dev/null 2>&1; then
  echo "Python 3 is required. Install it using your operating system's package manager." >&2
  exit 1
fi
python3 -m venv .venv
. .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
if [[ ! -f .env ]]; then
  cp .env.example .env
  python - <<'PY'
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
printf '\nSetup complete. Run: source .venv/bin/activate && python -m pocketremote\n'
printf 'Read-only diagnostics: python scripts/doctor.py\n'
