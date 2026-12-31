#!/usr/bin/env bash
set -Eeuo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
PYTHON_BIN="${PYTHON:-python}"

echo '[1/5] Python tests'
"$PYTHON_BIN" -m pytest -q

echo '[2/5] Python bytecode compilation'
"$PYTHON_BIN" -m compileall -q pocketremote tests

echo '[3/5] Python CLI smoke test'
"$PYTHON_BIN" -m pocketremote --help >/dev/null
"$PYTHON_BIN" -m pocketremote --check-config >/dev/null

if command -v node >/dev/null 2>&1; then
  echo '[4/5] JavaScript syntax'
  node --check web/app.js
  node --check web/library.js
  node --check web/library-ui.js
else
  echo '[4/5] JavaScript syntax skipped (Node.js not installed)'
fi

if command -v cargo >/dev/null 2>&1; then
  echo '[5/5] Rust tests'
  cargo test --manifest-path rust/Cargo.toml
else
  echo '[5/5] Rust tests skipped (cargo not installed)'
fi

echo 'Verification completed.'
