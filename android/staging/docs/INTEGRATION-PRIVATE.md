# Prangon native stage 1 combined — PRIVATE QA ONLY

Source in `android/`; no website-loaded UI. Based on launch-recovery 1.2.1 plus native signup/recovery/splash and an iOS-inspired shell. The combined signed development build uses the same package and signer, versionCode 6 / 1.3.0-dev. No production deployment or public download is authorized by this source integration.

Implemented native features and host wiring:
- Home RLS-scoped public/Close Friends feed, actual post-media viewer and native create/edit/crop/trim public or authorized Close Friends posts, stories, reels. Public thumbnails only from exact trusted public URLs; private marker resolves via fresh authorized signed URL. No legacy public-storage fallback.
- Fully native profile (embedded own Profile tab, other profile modal), people, follow/request, avatar/cover, profile themes, Close Friends, saved posts, notification preferences, reporting/support. Host account sign-out clears private caches and push enrollment first.
- Native Circles directory, feeds, discovery, posts, likes/comments/bookmarks, owner/membership management. Old host Circle composer and direct join path removed; private photos/legacy public private media blocked. Private invitations/creation gated.
- Native Messenger direct chats, search, replies and call controls, separate tested group/member/reactions/private-attachment/voice recording implementations behind migration gate. Compatible existing chat cipher is not end-to-end encryption.
- Native WebRTC foreground voice/video calling: existing trusted persisted call invite/ICE protocol, lifecycle/permission/notification invite route, no fake Connected state. Actual physical mic/camera, two-device network/TURN and background incoming delivery still need testing.
- Native Inbox with RLS-scoped notification tap routing and optional native notification enrollment controller. Native closed-app delivery requires actual Firebase Android config and server secret; website VAPID remains unchanged.

## Feature gates / staged SQL
`NativeFeatures.java` defaults `PRIVATE_CHAT_MIGRATION_READY=false` and `CIRCLE_MEMBERSHIP_HARDENED=false`. Do not enable until the staged SQL in `staged-migrations/` is reviewed, validated, migrated, compatible web rollout verified and private Android smoke tested. Legacy direct chat and public Circle behavior remains safe; gated controls do not use insecure fallbacks. Existing Close Friends private storage/RLS is already deployed and native signing is strict. Physical private audience test remains QA.

`NativeFeatures.FOREGROUND_CALLS_READY=true` uses the existing server invite protocol; a development build may connect actual WebRTC media only after user call/answer and permission. No relay/TURN credentials bundled. If network cannot establish media, displays failure/expiry. FCM config remains staged in `supabase/`; see `PRIVATE-NATIVE-FOUNDATION.md`.

## Reproducible private build
Install Android platform/build tools 35.0.0 and JDK17. Use exact official `io.github.webrtc-sdk:android:150.7871.10` Maven AAR SHA256 `a7fce0bd117e52e7dcf5f89a8a706ff4b7c03fb54f496fb404a03f87b215e343`. Obtain directly from official Maven repository. Set `PRANGON_WEBRTC_AAR=/path/to/android-150.7871.10.aar` and the original signing env variables listed in native foundation doc. Then `cd android && ./build-native-preview.sh`. Script refuses wrong artifact, verifies 64-bit ELF alignment, packages all 4 JNI ABIs uncompressed, aligns the APK at 16KB and signs/verifies using same signing identity. This is a native framework/JNI APK, not web content. Android 15 page-size compatibility also needs physical-device QA. WebRTC third-party upstream MIT/BSD/PATENTS attribution included in license assets; exact complete transitive notice bundle is a prerequisite before public release.

Optional FCM variant uses Gradle, the same pinned local AAR, and Android client google-services.json plus separate server prerequisites (never bundle service account key). No live FCM claim.

## QA
Mock suites run with actual combined Java source and a synthetic transport. Native runtime test uses Robolectric official Android framework jars and actual AAPT2 resources; test `android/runtime-test` with `gradle test -PtestSdks=35` or other SDK lists after building. The physical APK install on user's handset, scrolling, picker/gallery, actual login/verification, actual multi-user posting/privacy, live FCM, microphone/camera two-party WebRTC, TURN, background lifecycle, and licensed distribution must all be tested before release.
