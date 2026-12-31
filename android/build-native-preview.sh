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
rm -rf .build; mkdir -p .build/{classes,generated,dex,webrtc} release
: "${PRANGON_WEBRTC_AAR:?Provide the pinned native WebRTC AAR}"
expected="a7fce0bd117e52e7dcf5f89a8a706ff4b7c03fb54f496fb404a03f87b215e343"
actual="$(sha256sum "$PRANGON_WEBRTC_AAR" | cut -d' ' -f1)"
[[ "$actual" == "$expected" ]] || { echo "WebRTC artifact checksum mismatch" >&2; exit 1; }
python3 - "$PRANGON_WEBRTC_AAR" <<'PY2'
import pathlib,sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
 out=pathlib.Path('.build/webrtc')
 (out/'classes.jar').write_bytes(z.read('classes.jar'))
 for n in z.namelist():
  if n.startswith('jni/') and n.endswith('.so'):
   parts=n.split('/')
   if len(parts)!=3 or parts[1] not in ('arm64-v8a','armeabi-v7a','x86','x86_64'):raise SystemExit('Unexpected WebRTC JNI layout')
   target=out/'lib'/parts[1]/parts[2];target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(z.read(n))
PY2
WEBRTC_JAR=".build/webrtc/classes.jar"
# ELF load segments and ZIP offsets need 16 KB alignment on Android 15+.
if command -v readelf >/dev/null; then
 for so in .build/webrtc/lib/arm64-v8a/*.so .build/webrtc/lib/x86_64/*.so; do
  readelf -lW "$so" | awk '/^[[:space:]]*LOAD/ { if ($NF != "0x4000" && $NF != "0x10000") bad=1; found=1 } END{if(!found||bad)exit 1}' || { echo "JNI library alignment unsupported: $so" >&2; exit 1; }
 done
fi
"$T/aapt2" compile --dir app/src/main/res -o .build/resources.zip
"$T/aapt2" link -o .build/base.apk -I "$PLATFORM" --manifest app/src/main/AndroidManifest.xml --min-sdk-version 23 --target-sdk-version 35 \
  --version-code "${PRANGON_VERSION_CODE:-8}" --version-name "${PRANGON_VERSION_NAME:-1.3.0-dev.3}" --java .build/generated -A app/src/main/assets -0 mp3 --auto-add-overlay -R .build/resources.zip
"$JAVA_HOME/bin/javac" -source 8 -target 8 -classpath "$PLATFORM:$WEBRTC_JAR" -d .build/classes $(find app/src/main/java .build/generated -name '*.java')
"$JAVA_HOME/bin/jar" cf .build/classes.jar -C .build/classes .
"$T/d8" --release --min-api 23 --lib "$PLATFORM" --output .build/dex .build/classes.jar "$WEBRTC_JAR"
cp .build/base.apk .build/unsigned.apk
python3 - <<'PY'
import pathlib,zipfile
with zipfile.ZipFile('.build/unsigned.apk','a',compression=zipfile.ZIP_DEFLATED) as z:
 for p in pathlib.Path('.build/dex').glob('classes*.dex'): z.write(p,p.name)
 for p in pathlib.Path('.build/webrtc/lib').rglob('*.so'): z.write(p,str(p.relative_to('.build/webrtc')),compress_type=zipfile.ZIP_STORED)
PY
"$T/zipalign" -P 16 -f 4 .build/unsigned.apk .build/aligned.apk
"$T/apksigner" sign --ks "$PRANGON_KEYSTORE" --ks-key-alias "${PRANGON_KEY_ALIAS:-prangon}" --ks-pass env:PRANGON_STORE_PASSWORD --key-pass env:PRANGON_KEY_PASSWORD --out release/prangon.apk .build/aligned.apk
"$T/apksigner" verify --verbose --print-certs release/prangon.apk
"$T/zipalign" -P 16 -c 4 release/prangon.apk
"$T/aapt2" dump badging release/prangon.apk | grep -E "^package:|^minSdkVersion:|^targetSdkVersion:|^launchable-activity:"
sha256sum release/prangon.apk
stat -c 'APK bytes: %s' release/prangon.apk
