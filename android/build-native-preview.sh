#!/usr/bin/env bash
# Genuine native Android APK, no WebView/TWA/Vite assets.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Install Android platform 35 and build-tools 35.0.0}"
: "${JAVA_HOME:?Install JDK 17+}"
: "${PRANGON_KEYSTORE:?Set existing private signing keystore}"
: "${PRANGON_STORE_PASSWORD:?Set signing store password}"
: "${PRANGON_KEY_PASSWORD:?Set signing key password}"
export PATH="$JAVA_HOME/bin:$PATH"
T="$ANDROID_HOME/build-tools/35.0.0"; PLATFORM="$ANDROID_HOME/platforms/android-35/android.jar"
rm -rf .build; mkdir -p .build/{classes,generated,dex} release
"$T/aapt2" compile --dir app/src/main/res -o .build/resources.zip
"$T/aapt2" link -o .build/base.apk -I "$PLATFORM" --manifest app/src/main/AndroidManifest.xml --min-sdk-version 23 --target-sdk-version 35 \
  --version-code "${PRANGON_VERSION_CODE:-4}" --version-name "${PRANGON_VERSION_NAME:-1.2.0}" --java .build/generated --auto-add-overlay -R .build/resources.zip
"$JAVA_HOME/bin/javac" -source 8 -target 8 -classpath "$PLATFORM" -d .build/classes $(find app/src/main/java .build/generated -name '*.java')
"$JAVA_HOME/bin/jar" cf .build/classes.jar -C .build/classes .
"$T/d8" --release --min-api 23 --lib "$PLATFORM" --output .build/dex .build/classes.jar
cp .build/base.apk .build/unsigned.apk
python3 - <<'PY'
import pathlib,zipfile
with zipfile.ZipFile('.build/unsigned.apk','a',compression=zipfile.ZIP_DEFLATED) as z:
 for p in pathlib.Path('.build/dex').glob('classes*.dex'): z.write(p,p.name)
PY
"$T/zipalign" -f 4 .build/unsigned.apk .build/aligned.apk
"$T/apksigner" sign --ks "$PRANGON_KEYSTORE" --ks-key-alias "${PRANGON_KEY_ALIAS:-prangon}" --ks-pass env:PRANGON_STORE_PASSWORD --key-pass env:PRANGON_KEY_PASSWORD --out release/prangon.apk .build/aligned.apk
"$T/apksigner" verify --verbose --print-certs release/prangon.apk
"$T/zipalign" -c 4 release/prangon.apk
"$T/aapt2" dump badging release/prangon.apk | grep -E "^package:|^minSdkVersion:|^targetSdkVersion:|^launchable-activity:"
sha256sum release/prangon.apk
stat -c 'APK bytes: %s' release/prangon.apk
