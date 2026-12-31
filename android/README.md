# Prangon for Android
This is a small, Chrome-backed Trusted Web Activity for https://prangon.lovable.app/.
It uses Google's Android Browser Helper library rather than an embedded
WebView, allowing the website to use its normal browser authentication,
media/camera permissions and web notification behavior.

- Package: `app.prangon.android`
- Version: 1.0.0, code 1
- Android API: minimum 23, target 35
- Android Gradle Plugin 8.7.3, Gradle 8.10.2, JDK 17
- Google Android Browser Helper 2.5.0, AndroidX Browser 1.4.0

## Build
Install the official Android SDK platform 35 and build-tools 35.0.0, a
full JDK 17 and Gradle 8.10.2. Export ANDROID_HOME, JAVA_HOME and the private
signing variables PRANGON_KEYSTORE, PRANGON_STORE_PASSWORD and PRANGON_KEY_PASSWORD.
Then run `./build-release.sh`. The signed output is `release/prangon.apk`.

If the Java/Gradle Maven connection cannot resolve dependencies, the optional
`./build-manual.sh` uses curl to download the pinned official Google Maven
and Maven Central artifacts, and the official Android SDK AAPT2, D8,
zipalign and apksigner tools. This was the build method for the first signed
APK. It uses the same manifest, resources and Browser Helper dependencies.

Never commit a private signing key or password. Keep an offline encrypted
backup of the existing release keystore/password, use the same package and
certificate for every update, and increment versionCode/versionName before
building an update. The website's public `/.well-known/assetlinks.json` must
contain the actual certificate SHA-256 fingerprint to verify the app origin.

## Verify and publish
Run the following locally before replacing the website's downloadable APK:
- `apksigner verify --verbose --print-certs release/prangon.apk`
- `aapt2 dump badging release/prangon.apk`
- `sha256sum release/prangon.apk`

Publish the verified binary to `public/downloads/prangon.apk`, the public
Digital Asset Links JSON to `public/.well-known/assetlinks.json` and update
`src/lib/androidRelease.ts` with the actual size, version and artifact
SHA-256. The Menu hides the APK row when the static release cannot be
verified as present.

Installable APK structure and signature were validated with the official
tools. Physical-device installation and notification delivery need to be
tested on an Android device with a TWA-capable browser; without successful
site association the helper opens a Chrome Custom Tab instead.
