/** Android build runs the same React application from its own packaged assets. */
export const isNativeAndroid = import.meta.env.MODE === "android";
export const nativeGoogleOAuthEnabled = !isNativeAndroid; // Native account owner does not yet implement OAuth callbacks.
export const publicAppOrigin = () => isNativeAndroid ? "https://prangon.lovable.app" : window.location.origin;

/** Google OAuth requires this exact app callback in Supabase Auth's allowlist. */
export const authRedirectUrl = () => isNativeAndroid ? "app.prangon.android://auth/callback" : `${window.location.origin}/`;

/** Email verification may currently be hosted only on the public website.
 * Once verified, the same email/password account works in the Android app. */
export const verificationRedirectUrl = () => `${publicAppOrigin()}/`;
