# Prangon — genuinely native Android preview
Pure Android Java Activity and Views (native ScrollView, LinearLayout, Android
dialogs and input controls). No WebView, TWA, website-loaded screens, Vite
bundle or browser service worker. Uses existing Supabase Auth, PostgREST and
Storage directly with the project's publishable key; database RLS remains
the authority for reads and writes. Auth tokens are encrypted at rest with
Android Keystore AES-GCM; passwords are never saved.

Working preview scope:
- Existing account email/password login and logout, token refresh.
- Native scrolling latest public feed, post details, likes and comments.
- Native photo picker, public text/photo posting with storage upload and
  cleanup of incomplete posts.
- Circles browse, public membership join, circle posts, member posting.
- Profile public posts and own display name/bio edits.
- Inbox notification list/read/read-all, routing to supported native screens.
- Native direct-text chat, existing web protocol-compatible encrypted message
  content, conversation/contact list, history, read markers, foreground
  polling and idempotent send confirmation. Not end-to-end encrypted.
- 24-hour notes with audience, emoji/music-title metadata and reactions; own
  Close Friends list management.
- Public active story and public reel browsing, native photo/video viewing,
  story views and reel likes; publish public photo stories.

Not yet implemented: voice/video calling, group chats, chat attachments,
video-story creation, reel creation,
private/close-friends media, profile-theme fidelity, Google/signup/recovery
flows, and native closed-app FCM delivery. The existing full website remains
available; this APK never silently opens site screens. Native UI preview
explicitly labels those limitations. The native list is a real Android
ScrollView, avoiding previous WebView viewport/scroll behavior.

Build using official Android platform 35/build-tools 35.0.0 and JDK 17+:
```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk17
export PRANGON_KEYSTORE=/private/signing-key.p12
# Set PRANGON_STORE_PASSWORD and PRANGON_KEY_PASSWORD privately.
./build-native-preview.sh
```
Signed release: release/prangon.apk (package app.prangon.android, versionCode
5, versionName 1.2.1). The original signing key must be reused for updates.
No signing credential belongs in source control.

Native UI and API Java compile with the official SDK; signature and manifest
are statically verified, and core, direct chat, notes, Close Friends and media API contracts/rollback
were verified with a mock transport (no production data writes). No physical Android device or
KVM emulator was available to perform real install/scroll/render tests.
