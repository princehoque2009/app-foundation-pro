#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to Android SDK}"
: "${PRANGON_KEYSTORE:?Set path to stable private signing keystore}"
: "${PRANGON_STORE_PASSWORD:?Set signing store password}"
: "${PRANGON_KEY_PASSWORD:?Set signing key password}"
${GRADLE_BIN:-gradle} --no-daemon :app:assembleRelease
tools="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p release
"$tools/zipalign" -f 4 app/build/outputs/apk/release/app-release-unsigned.apk release/prangon-aligned.apk
"$tools/apksigner" sign --ks "$PRANGON_KEYSTORE" --ks-key-alias "${PRANGON_KEY_ALIAS:-prangon}" \
  --ks-pass env:PRANGON_STORE_PASSWORD --key-pass env:PRANGON_KEY_PASSWORD \
  --out release/prangon.apk release/prangon-aligned.apk
rm -f release/prangon-aligned.apk
"$tools/apksigner" verify --verbose --print-certs release/prangon.apk
