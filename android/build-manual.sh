#!/usr/bin/env bash
# Official SDK fallback for environments where Gradle cannot resolve Maven.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set Android SDK path (platform android-35 and build-tools 35.0.0 installed)}"
: "${JAVA_HOME:?Set full JDK 17 path}"
: "${PRANGON_KEYSTORE:?Set path to private signing keystore}"
: "${PRANGON_STORE_PASSWORD:?Set private keystore password}"
: "${PRANGON_KEY_PASSWORD:?Set key password}"
python3 scripts/fetch-android-dependencies.py
python3 scripts/build-manual.py
