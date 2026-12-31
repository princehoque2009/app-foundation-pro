#!/usr/bin/env bash
# Reproducible, owner-configured hybrid APK build. Generated assets/config are gitignored.
set -euo pipefail
cd "$(dirname "$0")"
: "${PRANGON_WEB_SOURCE:?Set absolute path to reviewed Android-adapted React source checkout}"
: "${PRANGON_FIREBASE_CLIENT_JSON:?Set local path to non-secret Android google-services.json}"
: "${ANDROID_HOME:?Install Android SDK 35 and build-tools}"
: "${JAVA_HOME:?Install JDK17}"
: "${PRANGON_KEYSTORE:?Set existing private signing keystore}"
: "${PRANGON_STORE_PASSWORD:?Supply signing store password securely}"
: "${PRANGON_KEY_PASSWORD:?Supply signing key password securely}"
export PRANGON_VERSION_CODE="${PRANGON_VERSION_CODE:-11}" PRANGON_VERSION_NAME="${PRANGON_VERSION_NAME:-1.3.0-rc.3}"
web="$(cd "$PRANGON_WEB_SOURCE" && pwd)"
config="$(realpath "$PRANGON_FIREBASE_CLIENT_JSON")"
python3 - "$config" <<'PY'
import json,sys
x=json.load(open(sys.argv[1]));assert 'private_key' not in x and x.get('project_info',{}).get('project_id')=='prangon-official';assert any(c.get('client_info',{}).get('android_client_info',{}).get('package_name')=='app.prangon.android' for c in x.get('client',[]));print('Validated Android client config (values withheld)')
PY
(cd "$web"; if [[ ! -x node_modules/.bin/vite ]]; then npm ci; fi; ./node_modules/.bin/vite build --mode android)
python3 - "$web/dist" "$PWD/app/src/main/assets/web" <<'PY'
import pathlib,sys,shutil
src=pathlib.Path(sys.argv[1]);dst=pathlib.Path(sys.argv[2]);assert (src/'index.html').is_file();assert dst.name=='web' and dst.parent.name=='assets'
if dst.exists():shutil.rmtree(dst)
dst.mkdir(parents=True)
for p in src.rglob('*'):
 if not p.is_file():continue
 rel=p.relative_to(src)
 if rel.parts[0] in ('.well-known','downloads') or p.name in ('sw.js','firebase-messaging-sw.js','robots.txt','sitemap.xml') or p.suffix in ('.apk','.idsig','.map'):continue
 q=dst/rel;q.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,q)
assert len(list((dst/'music').glob('*.mp3')))==8
# Originals and web fonts are in the generated local web bundle. Native-only duplicates are not needed in this variant.
for name in ('music','fonts'):
 legacy=dst.parent/name
 if legacy.is_dir():shutil.rmtree(legacy)
PY
if [[ "$config" != "$PWD/app/src/fcm/google-services.json" ]]; then install -m 600 "$config" app/src/fcm/google-services.json; fi
"${GRADLE_BIN:-gradle}" -PenableFcm=true :app:assembleFcmRelease --no-daemon
