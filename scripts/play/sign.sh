#!/usr/bin/env bash
set -euo pipefail
umask 077

bundle=${1:?Expected an unsigned bundle}
: "${PLAY_KEYSTORE_B64:?Missing upload keystore}" "${PLAY_KEY_ALIAS:?Missing upload alias}"
: "${PLAY_STORE_PASSWORD:?Missing store password}" "${PLAY_KEY_PASSWORD:?Missing key password}"

store=$(mktemp)
trap 'rm -f -- "$store"' EXIT
printf '%s' "$PLAY_KEYSTORE_B64" | base64 --decode > "$store"
unset PLAY_KEYSTORE_B64
unzip -tq "$bundle"
entries=$(unzip -Z1 "$bundle")
if grep -Eiq '^META-INF/[^/]+\.(RSA|DSA|EC)$' <<< "$entries"; then
  echo 'Expected an unsigned bundle.' >&2
  exit 1
fi

jarsigner -keystore "$store" -storepass:env PLAY_STORE_PASSWORD -keypass:env PLAY_KEY_PASSWORD \
  "$bundle" "$PLAY_KEY_ALIAS"
jarsigner -verify -strict -keystore "$store" -storepass:env PLAY_STORE_PASSWORD \
  "$bundle" "$PLAY_KEY_ALIAS"
