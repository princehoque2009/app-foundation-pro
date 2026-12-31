# Prangon Android hybrid RC3

Android app runs the reviewed original React/Vite UI from its packaged synthetic secure HTTPS origin. Native-only session authority and Firebase push are retained, but native call media is excluded; the existing web WebRTC implementation is the only call engine. See [HYBRID-PRIVATE-QA.md](HYBRID-PRIVATE-QA.md) for exact constraints and physical-device release gates.

RC3 addresses reported stuck loading with explicit local-origin v2 MessagePort readiness and hello acknowledgment, bounded Android startup Retry panel, and bounded web auth/settings/access loading. The Android-mode web source also includes a secure UUID fallback for older WebView; all final startup regression tests are synthetic, not physical-device confirmation.

Build with Android SDK 35, JDK 17, Gradle 8.10.2 and the same owner signing certificate. From reviewed hybrid-development checkout, set `PRANGON_WEB_SOURCE` to the reviewed Android-adapted web source directory and `PRANGON_FIREBASE_CLIENT_JSON` to the local, non-secret Android Firebase config for `prangon-official/app.prangon.android`. Set the original signing keystore/password environment variables securely and invoke `./android/build-hybrid-release.sh`. Official Gradle dependencies include AGP 8.8.2, Google Services 4.4.2 and Firebase Messaging 24.1.2. Do not commit provider/private credentials or generated web bundle/APK. The build stages Android-mode Vite dist exactly, excluding website service workers/downloads, and packages the original eight music tracks and licensed fonts. FCM enrollment and physical push/media/call tests remain required before public release.

Hybrid framework and APK validation sources are under `hybrid-qa/`. Legacy native-only UI tests/build script are not a valid hybrid release workflow.
