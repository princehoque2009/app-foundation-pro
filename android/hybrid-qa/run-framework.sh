#!/usr/bin/env bash
# Requires a locally built configured FCM release and cached official Robolectric/JUnit dependencies.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?SDK 35 required}"; : "${JAVA_HOME:?JDK17 required}"
: "${ROBOLECTRIC_CLASSPATH:?Supply official Robolectric 4.14.1 + JUnit 4.13.2 transitive runtime jars}"
: "${ROBOLECTRIC_DEPENDENCY_DIR:?Supply local official Robolectric instrumented Android SDK jars}"
export PRANGON_VERSION_CODE="${PRANGON_VERSION_CODE:-17}" PRANGON_VERSION_NAME="${PRANGON_VERSION_NAME:-1.3.0}"
"${GRADLE_BIN:-gradle}" --offline -I hybrid-qa/qa-runtime-deps.gradle -PenableFcm=true :app:writeHybridQaRuntimeDeps --no-daemon
q="$PWD/hybrid-qa/build"; mkdir -p "$q/classes" "$q/deps" "$q/resources/com/android/tools" "$q/tmp" "$q/home"
A="$PWD/app/build/outputs/apk/fcm/release/app-fcm-release.apk"; I="$PWD/app/build/intermediates"; test -s "$A"
printf 'android_merged_manifest=%s\nandroid_merged_resources=%s\nandroid_resource_apk=%s\nandroid_custom_package=app.prangon.android\n' "$I/packaged_manifests/fcmRelease/processFcmReleaseManifestForPackage/AndroidManifest.xml" "$PWD/app/src/main/res" "$A" > "$q/resources/com/android/tools/test_config.properties"
python3 - "$q" "$I" "$ANDROID_HOME" "$ROBOLECTRIC_CLASSPATH" <<'PY'
from pathlib import Path
import sys,zipfile,hashlib
q=Path(sys.argv[1]);i=Path(sys.argv[2]);sdk=Path(sys.argv[3]);jars=[]
for raw in (q/'runtime-dependencies.txt').read_text().splitlines():
 p=Path(raw)
 if p.suffix=='.aar':
  with zipfile.ZipFile(p) as z:
   for n in z.namelist():
    if n=='classes.jar' or (n.startswith('libs/') and n.endswith('.jar')):
     d=q/'deps'/(p.stem+'-'+hashlib.sha256(str(p).encode()).hexdigest()[:8]+'-'+n.split('/')[-1]);d.write_bytes(z.read(n));jars.append(str(d))
 elif p.suffix=='.jar':jars.append(str(p))
cp=[str(q/'classes'),str(q/'resources'),str(i/'javac/fcmRelease/compileFcmReleaseJavaWithJavac/classes'),str(i/'compile_and_runtime_not_namespaced_r_class_jar/fcmRelease/processFcmReleaseResources/R.jar')]+jars+[str(sdk/'platforms/android-35/android.jar')]+sys.argv[4].split(':');(q/'classpath').write_text(':'.join(cp))
PY
CP=$(cat "$q/classpath"); "$JAVA_HOME/bin/javac" -source 11 -target 11 -cp "$CP" -d "$q/classes" hybrid-qa/tests/*.java
"$JAVA_HOME/bin/java" --add-opens=java.base/java.io=ALL-UNNAMED -Xmx768m -Djava.io.tmpdir="$q/tmp" -Duser.home="$q/home" -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBOLECTRIC_DEPENDENCY_DIR" -Drobolectric.enabledSdks=35 -cp "$CP" org.junit.runner.JUnitCore app.prangon.android.NativeSplashResourceTest app.prangon.android.ReleaseUpdateCheckerTest app.prangon.android.HybridUpdateBridgeTest app.prangon.android.HybridMediaPermissionTest app.prangon.android.NativePushConsentTest app.prangon.android.NativeAccessSnapshotTest app.prangon.android.HybridSecurityTest app.prangon.android.HybridStartupTest app.prangon.android.HybridShellTest app.prangon.android.HybridFcmResourceTest app.prangon.android.IncomingCallNotificationTest app.prangon.android.RichNotificationUiTest
