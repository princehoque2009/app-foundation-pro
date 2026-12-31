package app.prangon.android;
/** Release gates: private preview remains off against the live database until
 * the staged schema/RLS migrations, compatible web deploy, and tests pass. */
final class NativeFeatures {
 static final boolean PRIVATE_CHAT_MIGRATION_READY=false;
 static final boolean CIRCLE_MEMBERSHIP_HARDENED=false;
 static final boolean CIRCLE_PRIVATE_MEDIA_READY=false;
 // Existing deployed Close Friends storage/RLS implementation is already in
 // use by web. Private markers must still be signed on every native open.
 static final boolean CLOSE_FRIENDS_MEDIA_READY=true;
 static final boolean FOREGROUND_CALLS_READY=true;
 static final boolean RICH_CHAT_NOTIFICATIONS_READY=false;
}
