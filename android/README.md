# Prangon standalone Android application
This is the installed Android app, not a Trusted Web Activity and not a link
to the hosted website. The complete Vite app is bundled in APK assets and
runs through a secure local Android WebView origin:
`https://appassets.androidplatform.net`. The same public Supabase project
configuration is bundled, so account, posts, circles, chat, storage and
other network data use the existing database directly.

Build with Android platform 35/build-tools 35.0.0, full JDK 17+, Node with
the repository dependencies installed, and the existing signing key:

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk17
export PRANGON_KEYSTORE=/private/path/prangon-release.p12
# Set PRANGON_STORE_PASSWORD and PRANGON_KEY_PASSWORD privately.
./android/build-native.sh
```

The script builds Vite in `android` mode, excludes site APKs, PWA workers and
assetlinks from the bundled files, compiles the Java shell with the official
AAPT2, javac and D8 tools, and signs/verifies the release with apksigner.
Output is `android/release/prangon.apk`. Never commit the keystore/password.
Use the original certificate for future updates and increase versionCode.

## Authentication and permissions
Existing email/password account login uses the same Supabase Auth service.
Email verification and password recovery open in the ordinary browser; after
verification/recovery, sign in to the Android app. Native Google PKCE OAuth
is implemented but intentionally disabled by default until
`app.prangon.android://auth/callback` is allowed in Supabase Auth. Then build
with `VITE_NATIVE_GOOGLE_OAUTH_ENABLED=true`; Google sign-in opens a trusted
system browser and returns via the app callback. Website OAuth is unchanged.

Camera/mic access uses Android permission dialogs and grants only trusted
local origin resources. File selection uses the system document picker;
camera capture uses granted one-off content URIs from private cache.
External HTTPS links open in the system browser; Prangon content deep links
resolve to the bundled local routes. System Back, keyboard and system-bar
insets are handled by the native shell. No WebView remote top-level website
rendering, cleartext, broad storage permission or JavaScript native bridge.

## Notification limitation
The website retains its working Web Push service. Android WebView doesn't
support that browser PushManager background-delivery path. In-app inbox,
texts and calls work while connected; native push while the app is fully
closed needs an actual Firebase Android app configuration, device FCM token
registration and server-side FCM sending credentials. This build does not
pretend those credentials or closed-app alerts are configured.

The bundled UI can launch independently of the hosted website; network
access is still required for database-backed content/authentication.
Physical Android install/runtime, camera and call media tests require a
real Android device. Signature, manifest, bundle and mocked web entry can
be verified in the build environment.
