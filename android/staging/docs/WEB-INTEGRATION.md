# Prangon web compatibility checkpoint (development branch only)

This branch stages the real Group Chat UI, direct/private media adapters, Circle privacy
adapters, TURN configuration support, and Notes/Stories original music. It is NOT
a production-deployed website or a publicly released Android application.

## Rollout gates
1. The owner manually publishes and verifies the direct-chat RPC compatibility already
   prepared on main. Keep the public Android download disabled until device QA.
2. Review and validate the staged Supabase migration drafts and actual database policies;
   apply the private chat/group and Circle membership/private media migration sequence
   only with compatible clients ready. Do not copy private attachments into public buckets.
3. Merge only reviewed function config stanzas; deploy scoped functions only after secrets
   and authentication prerequisites are configured. Native FCM, TURN, and rich message
   notifications require live configuration and two-device tests.
4. Run the end-to-end tests with actual owner-authorized test accounts on real devices;
   no new production users or messages were created in staged tests. Run clean build
   and smoke test at the owner’s publish entry point.

## Original music catalog
The eight supplied MP3s in public/music are newly composed original instrumentals
generated procedurally for Prangon; no protected recordings, samples or third-party
commercial songs are included. Catalog file lists stable IDs and local filenames.
Notes store prangon-music:<id>; Stories store {id,offsetMs,volume} inside sticker_data.music
without changing existing stickers. Older labels remain display-only. Playback stops
on pause, close or navigation; all audio URLs resolve only to local catalog files.
This is a starter catalog, not the Instagram commercial catalog. New tracks must be
original or otherwise authorized for use in Prangon prior to distribution.

Development tests: individual native and web source/mock tests passed for media,
profiles, privacy, calls, and original audio; combined web Vite production build passed.
Actual Chromium playback tests confirmed real Notes playback, Story clip preview,
metadata publication and viewer offset/volume with HTTP Range. Full real-account
device and private-circle/group rollout smoke tests remain necessary.
