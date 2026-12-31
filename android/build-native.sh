#!/usr/bin/env bash
# Reproducible standalone Android APK: bundle Vite UI and compile the small
# native Android shell using the official SDK tools. No website wrapper/TWA.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"
: "${ANDROID_HOME:?Set Android SDK path with platform android-35 and build-tools 35.0.0}"
: "${JAVA_HOME:?Set full JDK 17+ path}"
: "${PRANGON_KEYSTORE:?Set path to existing private signing keystore}"
: "${PRANGON_STORE_PASSWORD:?Set private signing store password}"
: "${PRANGON_KEY_PASSWORD:?Set private signing key password}"
VERSION_CODE="${PRANGON_VERSION_CODE:-2}"
VERSION_NAME="${PRANGON_VERSION_NAME:-1.1.0}"
TOOLS="$ANDROID_HOME/build-tools/35.0.0"
PLATFORM="$ANDROID_HOME/platforms/android-35/android.jar"
WORK="$HERE/.build"
export PATH="$JAVA_HOME/bin:$PATH"
mkdir -p "$WORK" "$HERE/release"
rm -rf "$WORK/classes" "$WORK/generated" "$WORK/dex"
mkdir -p "$WORK/classes" "$WORK/generated" "$WORK/dex"
if [[ "${SKIP_VITE_BUILD:-0}" != "1" ]]; then
  (cd "$REPO"; ./node_modules/.bin/vite build --mode android --outDir "$WORK/web" --emptyOutDir)
fi
test -f "$WORK/web/index.html"
# Do not recursively bundle the website's downloadable APK, PWA service
# workers or website-only Digital Asset Links into the local Android app.
rm -rf "$WORK/web/downloads" "$WORK/web/.well-known"
rm -f "$WORK/web/sw.js" "$WORK/web/firebase-messaging-sw.js" "$WORK/web/manifest.json"
find "$WORK/web" -type f -name '*.apk' -delete
python3 - "$WORK/web/index.html" <<'PY'
import pathlib,re,sys
p=pathlib.Path(sys.argv[1]);s=p.read_text()
s=re.sub(r'<link\b[^>]*\brel=["\']manifest["\'][^>]*>','',s,flags=re.I)
p.write_text(s)
PY
"$TOOLS/aapt2" compile --dir "$HERE/app/src/main/res" -o "$WORK/resources.zip"
"$TOOLS/aapt2" link -o "$WORK/base.apk" -I "$PLATFORM" --manifest "$HERE/app/src/main/AndroidManifest.xml" \
  --min-sdk-version 23 --target-sdk-version 35 --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java "$WORK/generated" --auto-add-overlay -R "$WORK/resources.zip"
"$JAVA_HOME/bin/javac" -source 8 -target 8 -classpath "$PLATFORM" -d "$WORK/classes" \
  $(find "$HERE/app/src/main/java" "$WORK/generated" -type f -name '*.java')
"$JAVA_HOME/bin/jar" cf "$WORK/classes.jar" -C "$WORK/classes" .
"$TOOLS/d8" --release --min-api 23 --lib "$PLATFORM" --output "$WORK/dex" "$WORK/classes.jar"
cp "$WORK/base.apk" "$WORK/unsigned.apk"
python3 - "$WORK" <<'PY'
import pathlib,sys,zipfile
w=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(w/'unsigned.apk','a',compression=zipfile.ZIP_DEFLATED) as z:
 for dex in sorted((w/'dex').glob('classes*.dex')): z.write(dex,dex.name)
 for asset in sorted((w/'web').rglob('*')):
  if asset.is_file(): z.write(asset,'assets/web/'+asset.relative_to(w/'web').as_posix())
PY
"$TOOLS/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
"$TOOLS/apksigner" sign --ks "$PRANGON_KEYSTORE" --ks-key-alias "${PRANGON_KEY_ALIAS:-prangon}" \
  --ks-pass env:PRANGON_STORE_PASSWORD --key-pass env:PRANGON_KEY_PASSWORD \
  --out "$HERE/release/prangon.apk" "$WORK/aligned.apk"
"$TOOLS/apksigner" verify --verbose --print-certs "$HERE/release/prangon.apk"
"$TOOLS/zipalign" -c 4 "$HERE/release/prangon.apk"
"$TOOLS/aapt2" dump badging "$HERE/release/prangon.apk" | grep -E "^package:|^minSdkVersion:|^targetSdkVersion:|^launchable-activity:"
sha256sum "$HERE/release/prangon.apk"
stat -c 'APK bytes: %s' "$HERE/release/prangon.apk"
