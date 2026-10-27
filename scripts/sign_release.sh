#!/usr/bin/env bash
# Run locally in a trusted terminal. Passwords are never placed in command arguments.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
if [[ -z "${TRUESIGHT_KEYSTORE:-}" ]]; then
  read -r -p 'Existing release keystore (absolute path or ~/): ' TRUESIGHT_KEYSTORE
fi
case "$TRUESIGHT_KEYSTORE" in
  "~/"*) TRUESIGHT_KEYSTORE="$HOME/${TRUESIGHT_KEYSTORE:2}" ;;
  "~") TRUESIGHT_KEYSTORE="$HOME" ;;
esac
if [[ ! -f "$TRUESIGHT_KEYSTORE" ]]; then
  printf 'Keystore not found: %s\n' "$TRUESIGHT_KEYSTORE" >&2
  exit 1
fi
TRUESIGHT_KEYSTORE="$(realpath -e -- "$TRUESIGHT_KEYSTORE")"
TRUESIGHT_KEY_ALIAS="${TRUESIGHT_KEY_ALIAS:-truesight-release}"
if [[ -z "${TRUESIGHT_STORE_PASSWORD:-}" ]]; then
  read -r -s -p 'Keystore password: ' TRUESIGHT_STORE_PASSWORD
  printf '\n'
fi
if [[ -z "${TRUESIGHT_KEY_PASSWORD:-}" ]]; then
  read -r -s -p 'Key password (Enter to use keystore password): ' TRUESIGHT_KEY_PASSWORD
  printf '\n'
  TRUESIGHT_KEY_PASSWORD="${TRUESIGHT_KEY_PASSWORD:-$TRUESIGHT_STORE_PASSWORD}"
fi
export TRUESIGHT_KEYSTORE TRUESIGHT_KEY_ALIAS TRUESIGHT_STORE_PASSWORD TRUESIGHT_KEY_PASSWORD
export TRUESIGHT_SIGNING_SHA256="$(tr -d '\n\r' < config/release/signing-certificate.sha256)"
trap 'unset TRUESIGHT_STORE_PASSWORD TRUESIGHT_KEY_PASSWORD' EXIT
./gradlew --no-daemon --offline :app:assembleRelease :app:bundleRelease
python3 scripts/verify_artifacts.py
printf 'Signed artifacts verified locally. Nothing has been published.\n'
