#!/usr/bin/env bash
# Creates the development-only debug signing key expected by app/build.gradle.kts.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
keystore="${repo_root}/debug.keystore"

if [[ -s "${keystore}" ]]; then
  echo "debug.keystore already exists: ${keystore}"
  exit 0
fi

if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/keytool" ]]; then
  keytool_bin="${JAVA_HOME}/bin/keytool"
else
  keytool_bin="$(command -v keytool || true)"
fi
if [[ -z "${keytool_bin}" ]]; then
  echo "keytool not found; install a JDK or set JAVA_HOME" >&2
  exit 1
fi

part="${keystore}.part"
rm -f "${part}"
trap 'rm -f "${part}"' EXIT

"${keytool_bin}" -genkeypair -noprompt \
  -keystore "${part}" -storepass android -keypass android \
  -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" \
  -keyalg RSA -keysize 2048 -validity 10000
mv -f "${part}" "${keystore}"
echo "Created ${keystore}"
