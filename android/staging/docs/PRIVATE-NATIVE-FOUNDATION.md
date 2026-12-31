# Prangon native Android foundation (private, not published)

The latest source is genuinely native Android Java Activity/Views. It does not embed or load the website as an app screen. It keeps the existing Supabase Auth/PostgREST/Storage backend, public publishable key, and original package/signing identity.

## Auth and shell
- Existing account email/password, secure encrypted Android Keystore session, process-singleton auth client shared by optional Firebase service, token refresh, and stale response rejection after logout/account changes.
- Native signup with matching username/password/date-of-birth rules and metadata; confirmation/resend; existing Supabase verification email opens the browser. Sign in after verifying.
- Native recovery email uses the existing authenticated website Settings → Account password update route when native callback is not configured. If the recovery email contains a numeric OTP, the native form verifies it against Supabase and only permits password reset before returning to sign-in. Browser recovery route must be included in Supabase redirect allowlist. Do not change auth email templates until separately approved and tested.
- Optional PKCE Google and recovery app callback are **disabled** in `NativeAuthConfig.java`. To enable, configure Supabase Auth Google provider and exact Additional Redirect URL `app.prangon.android://auth/callback`, test actual provider on signed Android, then enable relevant constants. The flow uses a one-time in-memory random PKCE verifier (no tokens accepted from links, no website UI embedded); process death requires restarting the flow. Browser credentials remain in the OS browser.
- iOS-inspired **native** shell: large titles, actual logo, grouped inset surfaces, floating rounded translucent navigation, native scroll, dark/light themes, 44–50dp controls.
- Android 12+ system splash uses Prangon icon and light/dark colors; older devices use centered legacy starting drawable. Activity changes to the normal theme before super.onCreate. No artificial splash delay. Old wrapper launcher aliases remain.

## Optional native FCM (not configured/deployed)
Web Push/VAPID remains separate and unaffected. The FCM Android SDK uses Google's native push transport; a public web Firebase configuration is insufficient.

Owner configuration required:
1. In the existing Firebase project **prangon-official**, register an Android app with package `app.prangon.android`. Download its non-secret Android client **google-services.json** and install privately at `android/app/src/fcm/google-services.json` (gitignored). Never substitute the web app ID. The original signing certificate fingerprint is available from apksigner. Google Play services are required on the device.
2. Enable Firebase Cloud Messaging HTTP v1 API. Prefer a dedicated server identity with the minimum Firebase Cloud Messaging API Admin role for the target project. Put the service account credential JSON only into the **Supabase Edge Function secret** `PRANGON_FCM_SERVICE_ACCOUNT_JSON` through the authorized secret-management dashboard. Never paste a private key in chat, commit it, bundle it, or upload it as Android client config. Use existing secret/Vault infrastructure only through approved deployment.
3. Review/apply the staged migration `supabase/migrations/20261231110500_native_fcm_push_prerequisites.sql`, then deploy `supabase/functions/send-native-push` with verify_jwt=false (internal one-time HMAC proof; no unauthenticated send route). The migration is separate from web push and creates a private native token table and dedicated outbox/cron. Never apply until source review and test account/device are ready.
4. Build the configured FCM variant with official Android SDK 35, JDK17 and Gradle 8.10.2. Example:
   ```sh
   cd android
   gradle -PenableFcm=true :app:assembleFcmRelease
   ```
   Reuse original private signing key via environment variables. For the dependency-free core, use `build-native-preview.sh`; it intentionally excludes FCM SDK and service. APK cannot claim background push until configured FCM build, backend prerequisites and real signed device verify delivery. The FCM variant supports Android 7+ devices with Google Play services.
5. Real test: sign in to authorized test account on physical device, consent to Android notification permission, confirm registration through private aggregate counts; receive another account's authorized activity while foreground/background/closed, including logout/account switch, Android permission denial, token rotation, stale invite and opt-out. Android force-stopped apps and restricted OEM devices may not receive until reopened. No test with actual user's private account data without approved test scope.

### Privacy and reliability
Registration is consented and scoped to JWT user. Native device tokens never leave private server table via PostgREST; anonymous access is rejected. Same-account token rotation is supported; cross-account transfer requires both same high-entropy installation ID and current FCM token, not installation ID alone. Sign-out invalidates local opt-in before server unregister; even offline sign-out suppresses old-account alerts. FCM service verifies current account, local consent, OS permission, expiry, and recipient ID before showing generic text; tapping uses own-user authorized RLS query. No private text is in FCM payload. Server HTTP v1 OAuth signs RSA JWT, caches short-lived access token, handles unregistered vs transient failures without logging any tokens. Native queue uses separate domain HMAC/nonce and lease, does not affect website push.

## Tests
- Signed build, aapt2/manifest/D8/signature and API contract tests use existing signer; private candidate only.
- Local mock tests in `tests` (no production writes), including `NativeAuthApiTest.java`, `native-push-sql.mjs` (PGlite), and `fcm-http-test.cjs` (synthetic RSA key and intercepted transport).
- Genuine JVM Android framework tests under `android/runtime-test`: run signed core build first to create `.build/base.apk`, then from runtime-test `gradle test`. SDK23/26/30/35 parameterized; optional `-PtestSdks=35` for restricted resources. It checks APK resources/starting theme, cold launch/recovery from corrupt encrypted prefs, and mock-backed sign-in/navigation without production calls. Android SDK 35 and JDK17 required. Actual physical phone install/scroll/notifications remain final QA.
- FCM client Java compiles against official Firebase SDK 24.1.2 and official Play Services classes; full Firebase APK/build and provider send still depend on Android app config and backend credential.
