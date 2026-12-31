# Prangon native Android — private development

Genuinely native Android Java/Views using existing Supabase backend, not a browser or website wrapper. Current development version 1.3.0-dev.2, versionCode 7. Do not publish until the release gates are satisfied.

See repository checkpoint `docs/NEXT-PRIVATE-QA.md` for exact capability status, staged SQL and credentials, privacy/lifecycle design, tests and physical Android QA; `docs/PRIVATE-NATIVE-FOUNDATION.md` for Auth and FCM setup; `docs/TURN-PRIVATE.md` for relay setup. Feature flags for unapplied group/private attachment, Circle privacy and rich notification changes default off. Existing website remains separate.

Private build requires JDK17, Android SDK platform/build tools 35.0.0, pinned WebRTC Android AAR SHA256 a7fce0bd117e52e7dcf5f89a8a706ff4b7c03fb54f496fb404a03f87b215e343, and original signing key/environment supplied privately:

```sh
export ANDROID_HOME=/path/to/sdk
export JAVA_HOME=/path/to/jdk17
export PRANGON_WEBRTC_AAR=/path/to/android-150.7871.10.aar
export PRANGON_KEYSTORE=/path/to/private-key.p12
# PRANGON_STORE_PASSWORD, PRANGON_KEY_PASSWORD set privately.
./build-native-preview.sh
```

Script verifies native dependencies, uncompressed JNI/audio packaging, 16KB alignment and signature. `release/prangon.apk` is a private QA artifact, not included in source control. Optional FCM Gradle build requires matching Android Firebase client configuration and server-only credential deployment; never put private keys in source. No public APK release is implied by this development build.

Runtime QA: build first to create `.build/base.apk`, then run `cd runtime-test && gradle test -PtestSdks=35 --tests '*StartupTest' --tests '*RichNotificationUiTest'`. See checkpoint docs for representative lower APIs, music and visual test options. Do not confuse framework simulation or mocked request contracts with physical handset verification.
