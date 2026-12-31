# Prangon private hybrid Android release candidate

This variant packages the reviewed original React/Vite Android-mode UI inside a secure synthetic HTTPS origin. It does not load the hosted website to render UI. Native authority is limited to encrypted auth/session refresh, consent-gated FCM, secure notification routes, platform links and user-authorized capture. The JavaScript runtime receives only access-token session snapshots in memory; native refresh tokens are never passed into the WebView. Third-party frames, remote top-level rendering, arbitrary Java interfaces, cleartext, mixed content, file navigation and browser service workers are denied. Native logout/account replacement clears HTTP cache only if an existing native account changed; no clearing on ordinary refresh, login of the same identity, or UI/theme storage.

Build `./build-hybrid-release.sh` from the Android source with the separately reviewed Android-adapted web source checkout, legitimate public Android Firebase client file, Android SDK35/JDK17/Gradle8.10.2, and owner signing credentials supplied via private environment variables. Generated `assets/web` and Google Services client file are gitignored. No service-account credential belongs in this APK/source. Build uses official Maven Google and Central dependencies. Android source retains legacy native classes for rollback but Gradle excludes `NativeCalls`/`NativeCallForegroundService` and native WebRTC AAR from the hybrid APK. Existing web WebRTC is the single call-media engine; foreground-service microphone/camera permissions are absent. Regular Android microphone/camera permissions require explicit recent local user gesture and consent. Incoming native CallStyle alert opens the real authorized ringing invitation, but no auto answer, full-screen takeover, or guaranteed ongoing background camera/microphone session. Background/closed-app FCM depends on real server setup and physical device permission/enrollment. Production schema gates remain unchanged until reviewed independently.

The build copies the exact local Vite output excluding downloadable APKs, website association files, web push service workers, SEO files and sourcemaps. All eight original audio tracks and licensed web fonts remain local. Physical WebView rendering, real account/device upgrades, camera/mic/codec/call signaling/relay, background FCM and OEM notification policy require authorized phone QA. Framework and Chromium fixtures are not actual handset/provider delivery tests. No public deployment follows from this private build.

## Actual RC2 QA results

Final Gradle FCM release 44 tasks, release lint passed. SDK35 actual packed APK resources + 53 real FCM runtime artifacts: framework **9/9 PASS**, including secure native shell initial local launch, bundled HTML/CSP, fonts and MP3 byte range, native-only refresh/token isolation, actual FirebaseOptions + private receiver/permission config, account-change cache policy, verified live incoming invite route, rich message/decline notification actions. Android-mode exact React Chromium fixture final PASS (authenticated own-user data, native auth and refresh/consent/routes/logout, no browser token persistence or real browser auth request). Static ZIP bundle byte hashes, actual Firebase SDK/config, original signer, and 16KB alignment PASS; no dormant native call-media engine/JNI in APK. These are synthetic framework/browser tests, not physical phone or live FCM delivery.

## RC3 startup recovery

Reported RC2 physical stuck-loading bug motivated two exact native source changes: origin-bound v2 MessagePort offer/explicit hello acknowledgment, earlier offers remain valid until selected, bounded trusted document readiness polling and a 26-second native startup watchdog with Retry plus stage diagnosis (including main-frame error and renderer recovery). The reviewed Android web bundle now has a cryptographically secure Android-only randomUUID fallback based on getRandomValues, bounded auth/setup and explicit 12-second fail-closed account/settings UI Retry deadline. Native UID/session/token authority and FCM consent/receiver security are unchanged. Actual browser race, first-launch cold onboarding/login, and offline account-check recovery/retry fixtures passed on final source. Native watchdog/delayed first port framework fixture passed. These checks mitigate concrete startup defects but do not prove the user's handset fixed; the new private APK must be tested there before any public release.

## RC4 account access startup optimization

API35 synthetic NativeAccessSnapshotTest verifies exact actor and session revision, a ten-second maximum lifetime, no duplicate profile or refresh transport calls, invalidation on account switch, fail-closed mismatch and active suspension. Browser fixtures independently exercise the delayed profile check, initial public settings read, offline recovery and notification read tracking. No production data or network writes are used by test fixtures. These are not physical phone end-to-end tests.

## RC5 Android document scrolling

The reviewed Android-mode React source fixes the double root scroll-container issue demonstrated with mobile touch swipes. Verify actual bundled React WebView startup and touch scrolling on the owner's device; Chromium touch fixtures and native framework resource tests are complementary and are not physical WebView device evidence.

## Build 14 native enrollment consent

Run NativePushConsentTest with the existing packed SDK35 framework suite to verify explicit permission only, deny handling, late callback refusal, account-bound enrollment, opt-out persistence and recreation retention without silent unregister. Actual Android-origin browser consent fixture exercises Home, Settings and identity changes with fake transport. Physical handset still must confirm the changed prompt and call behavior.

## Build 15 media permission lifecycle

Existing physical RC5 real audio/video calls connected both parties. Build 15 removes repeated custom camera/microphone confirmations without relaxing OS permission checks or secure local-origin policy. New HybridMediaPermissionTest exercises actual NativeActivity with synthetic PermissionRequest instances, distinct OS callback codes, exact owner/epoch/document, repeated pre-granted requests, partial denial, denied unknown/untrusted/no-gesture, stale and cancelled callbacks. Physical build15 upgrade/repeated-call UX remains a device check.

## Build 16 update checker

ReleaseUpdateCheckerTest verifies strictly validated same-host versioned APK metadata, higher installed version, disabled/invalid/unsafe input, bounded offline retries, cached results and snooze. HybridUpdateBridgeTest exercises the actual signed-in trusted Home bridge, exact newer version and recent native gesture before explicit external browser ACTION_VIEW. No automatic install or permission. The popup hides during active/incoming calls. Android package signing continuity remains the device install guard; no remote code or update payload is silently installed.

## Build 17 branded splash

Verify the actual packed manifest retains PrangonStartingTheme; API31+ style refers to the high-resolution 512px original splash mark and centered 200dp × 61dp wordmark in the standard 200dp × 80dp branding slot. API24–30 uses the exact-aspect 224dp × 68dp original wordmark on the splash background. Original source artwork is preserved byte-for-byte in drawable-nodpi inputs. The Android system splash remains device-controlled without intentional native delays.
