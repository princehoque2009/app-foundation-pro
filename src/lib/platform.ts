/** Android build runs the same React application from its own packaged assets. */
export const isNativeAndroid = import.meta.env.MODE === "android";
// Older Android System WebView releases have getRandomValues but not
// randomUUID. Existing app APIs use randomUUID for chat, stories and presence.
if (isNativeAndroid && typeof crypto !== "undefined" &&
    typeof crypto.randomUUID !== "function" && typeof crypto.getRandomValues === "function") {
  Object.defineProperty(crypto, "randomUUID", { configurable:true, value: () => {
    const b=crypto.getRandomValues(new Uint8Array(16)); b[6]=(b[6]&15)|64; b[8]=(b[8]&63)|128;
    const hex=Array.from(b,n=>n.toString(16).padStart(2,"0")).join("");
    return [hex.slice(0,8),hex.slice(8,12),hex.slice(12,16),hex.slice(16,20),hex.slice(20)].join("-");
  }});
}
export const nativeGoogleOAuthEnabled = !isNativeAndroid; // Native account owner does not yet implement OAuth callbacks.
export const publicAppOrigin = () => isNativeAndroid ? "https://prangon.lovable.app" : window.location.origin;

/** Google OAuth requires this exact app callback in Supabase Auth's allowlist. */
export const authRedirectUrl = () => isNativeAndroid ? "app.prangon.android://auth/callback" : `${window.location.origin}/`;

/** Email verification may currently be hosted only on the public website.
 * Once verified, the same email/password account works in the Android app. */
export const verificationRedirectUrl = () => `${publicAppOrigin()}/`;
