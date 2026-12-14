#!/usr/bin/env bash
set -euo pipefail

scripts=$(cd "$(dirname "$0")" && pwd)
sandbox=$(mktemp -d)
trap 'rm -rf -- "$sandbox"' EXIT
cd "$sandbox"
export RUNNER_TEMP="$sandbox" GNUPGHOME="$sandbox/gnupg"
mkdir -m 700 "$GNUPGHOME"

bundle=app/build/outputs/bundle/release/app-release.aab
map=app/build/outputs/mapping/release/mapping.txt
id=app/build/crashlytics/release/mappingFileId.txt
mkdir -p "$(dirname "$bundle")" "$(dirname "$map")" "$(dirname "$id")"
echo 'sample' > sample.txt
zip -q "$bundle" sample.txt
echo 'original map' > "$map"
echo 'original id' > "$id"
sha256sum "$map" "$id" > checksums

PLAY_TRANSFER_PASSWORD=$(openssl rand -hex 32)
export PLAY_TRANSFER_PASSWORD
bash "$scripts/transfer.sh" pack
rm "$bundle" "$map" "$id"
if PLAY_TRANSFER_PASSWORD=incorrect bash "$scripts/transfer.sh" bundle 2>/dev/null; then exit 1; fi
bash "$scripts/transfer.sh" bundle
test ! -e "$map"
test ! -e "$id"

PLAY_STORE_PASSWORD=$(openssl rand -hex 12)
PLAY_KEY_PASSWORD=$(openssl rand -hex 12)
export PLAY_STORE_PASSWORD PLAY_KEY_PASSWORD PLAY_KEY_ALIAS=example
keytool -genkeypair -keystore test.jks -storetype JKS -alias "$PLAY_KEY_ALIAS" \
  -keyalg RSA -validity 3650 -dname CN=Test -storepass:env PLAY_STORE_PASSWORD -keypass:env PLAY_KEY_PASSWORD
PLAY_KEYSTORE_B64=$(base64 -w 0 test.jks)
export PLAY_KEYSTORE_B64
bash "$scripts/sign.sh" "$bundle"
if bash "$scripts/sign.sh" "$bundle"; then exit 1; fi

rm "$bundle"
bash "$scripts/transfer.sh" mapping
sha256sum --check checksums
test ! -e "$bundle"
