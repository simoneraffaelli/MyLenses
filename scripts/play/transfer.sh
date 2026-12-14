#!/usr/bin/env bash
# The repository is public. Only encrypted intermediates may cross runner boundaries.
set -euo pipefail
umask 077
: "${PLAY_TRANSFER_PASSWORD:?Missing artifact passphrase}"
archive="${RUNNER_TEMP:?}/play.tar.gpg"
files=(
  app/build/outputs/bundle/release/app-release.aab
  app/build/outputs/mapping/release/mapping.txt
  app/build/crashlytics/release/mappingFileId.txt
)
crypt() {
  gpg --batch --yes --no-symkey-cache --pinentry-mode loopback --passphrase-fd 3 \
    "$@" 3<<<"$PLAY_TRANSFER_PASSWORD"
}

case "$1" in
  pack)
    for file in "${files[@]}"; do test -s "$file"; done
    tar -cf - "${files[@]}" | crypt --symmetric --cipher-algo AES256 --output "$archive"
    ;;
  bundle) crypt --decrypt "$archive" | tar -xf - "${files[0]}" ;;
  mapping) crypt --decrypt "$archive" | tar -xf - "${files[1]}" "${files[2]}" ;;
  *) exit 2 ;;
esac
