import { isNativeAndroid } from "@/lib/platform";
import { supabase } from "@/integrations/supabase/client";

const urlBase64ToUint8Array = (base64String: string): Uint8Array<ArrayBuffer> => {
  const padding = "=".repeat((4 - (base64String.length % 4)) % 4);
  return Uint8Array.from(window.atob((base64String + padding).replace(/-/g, "+").replace(/_/g, "/")), c => c.charCodeAt(0));
};
const arrayBufferToBase64 = (buffer: ArrayBuffer | null) => {
  if (!buffer) return "";
  let binary = "";
  new Uint8Array(buffer).forEach(b => { binary += String.fromCharCode(b); });
  return window.btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

const isIosWithoutInstallation = () => {
  if (typeof navigator === "undefined" || typeof window === "undefined") return false;
  const ios = /iPhone|iPad|iPod/.test(navigator.userAgent) ||
    (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  return ios && !(window.matchMedia("(display-mode: standalone)").matches || (navigator as Navigator & { standalone?: boolean }).standalone);
};

export const isPushSupported = () => !isNativeAndroid && typeof window !== "undefined" &&
  window.isSecureContext && "serviceWorker" in navigator && "PushManager" in window && "Notification" in window &&
  !isIosWithoutInstallation();

export const pushUnsupportedMessage = () => {
  if (isNativeAndroid) return "In-app alerts and calls work while Prangon is running. Native push notifications while the Android app is closed are not enabled yet.";
  if (typeof navigator === "undefined") return "Push is unavailable in this browser.";
  if (isIosWithoutInstallation())
    return "On iPhone or iPad, open Prangon in Safari, tap Share → Add to Home Screen, then open the installed app.";
  if (!window.isSecureContext) return "Push notifications require a secure HTTPS connection.";
  return "Open Prangon in a supported browser (Chrome, Edge, Firefox, or a supported installed web app).";
};

export const registerPushServiceWorker = async () => {
  if (!isPushSupported()) return null;
  return navigator.serviceWorker.register("/sw.js", { scope: "/" });
};

const withTimeout = <T,>(promise: Promise<T>, message: string, ms = 12_000): Promise<T> => {
  let timer: ReturnType<typeof setTimeout>;
  return Promise.race([promise, new Promise<T>((_, reject) => { timer = setTimeout(() => reject(new Error(message)), ms); })])
    .finally(() => clearTimeout(timer));
};

const ensureActiveWorker = async () => {
  const registration = await withTimeout(registerPushServiceWorker(), "Service worker registration timed out. Reload Prangon and try again.");
  if (!registration) throw new Error(pushUnsupportedMessage());
  const expected = new URL("/sw.js", window.location.origin).href;
  // Wait for the expected worker itself, not an unrelated active Firebase worker.
  if (registration.active?.scriptURL !== expected || registration.active.state !== "activated") {
    await withTimeout(new Promise<void>((resolve, reject) => {
      const worker = registration.installing || registration.waiting || registration.active;
      if (!worker) { reject(new Error("Prangon's service worker is not active. Reload this page.")); return; }
      const monitor = () => {
        if (worker?.state === "activated" && worker.scriptURL === expected) {
          worker.removeEventListener("statechange", monitor); resolve();
        } else if (worker?.state === "redundant") {
          worker.removeEventListener("statechange", monitor); reject(new Error("Prangon's service worker could not install. Reload this page."));
        }
      };
      worker.addEventListener("statechange", monitor);
      monitor();
    }), "Service worker did not activate. Reload Prangon and try again.");
  }
  return registration;
};

let configCache: { key: Uint8Array<ArrayBuffer>; expires: number } | null = null;
let configRequest: Promise<Uint8Array<ArrayBuffer>> | null = null;
export const loadPushConfiguration = async () => {
  if (configCache && Date.now() < configCache.expires) return configCache.key;
  if (configRequest) return configRequest;
  configRequest = (async () => {
    const { data, error } = await withTimeout(
      supabase.functions.invoke("send-push-notification", { method: "GET" }),
      "Couldn’t reach Prangon's push service. Check your connection."
    );
    if (error) {
      const status = (error as { context?: Response }).context?.status;
      if (status === 503) throw new Error("Prangon's push service is not configured yet. Please contact support.");
      throw new Error("Couldn’t reach Prangon's push service. Please try again.");
    }
    if (typeof data?.publicKey !== "string" || !/^[A-Za-z0-9_-]{87}$/.test(data.publicKey))
      throw new Error("Prangon's push service returned an invalid configuration.");
    const key = urlBase64ToUint8Array(data.publicKey);
    try {
      if (key.length !== 65 || key[0] !== 4) throw new Error("Invalid key");
      // A 65-byte string is not necessarily an actual P-256 curve point.
      await crypto.subtle.importKey("raw", key, { name: "ECDH", namedCurve: "P-256" }, false, []);
    } catch { throw new Error("Prangon's push service returned an invalid public key."); }
    configCache = { key, expires: Date.now() + 5 * 60_000 };
    return key;
  })();
  try { return await configRequest; } finally { configRequest = null; }
};

export interface PushSetup {
  registration: ServiceWorkerRegistration;
  key: Uint8Array<ArrayBuffer>;
}
const preparePushSetup = async (): Promise<PushSetup> => {
  const [registration, key] = await Promise.all([ensureActiveWorker(), loadPushConfiguration()]);
  return { registration, key };
};

const sameKey = (subscription: PushSubscription, key: Uint8Array<ArrayBuffer>) => {
  const current = subscription.options.applicationServerKey;
  return !!current && current.byteLength === key.length && new Uint8Array(current).every((value, i) => value === key[i]);
};

const browserSubscription = async (setup: PushSetup) => {
  try {
    return await withTimeout(setup.registration.pushManager.subscribe({
      userVisibleOnly: true, applicationServerKey: setup.key,
    }), "The browser's push service timed out. Check your internet connection and try again.", 20_000);
  } catch (error) {
    if (error instanceof DOMException) {
      if (error.name === "NotAllowedError") throw new Error("Your browser blocked notification enrollment. Allow notifications in browser settings, then try again.");
      if (error.name === "AbortError" || error.name === "NotSupportedError")
        throw new Error("The browser could not register with its push service. Try a supported browser without network restrictions.");
      if (error.name === "InvalidAccessError") throw new Error("The push service's public key is invalid. Please contact support.");
    }
    throw error;
  }
};

/** Must be called from a button/switch user gesture. Never prompt on login. */
export const subscribeToPush = async (prepared?: PushSetup, forceRepair = false): Promise<boolean> => {
  if (!isPushSupported()) throw new Error(pushUnsupportedMessage());

  const permission = Notification.permission === "default" ? await Notification.requestPermission() : Notification.permission;
  if (permission !== "granted") return false;
  // Repair always fetches the current server key instead of reusing a cached config.
  if (forceRepair) { configCache = null; configRequest = null; }
  const setup = forceRepair ? await preparePushSetup() : prepared ?? await preparePushSetup();
  let subscription = await setup.registration.pushManager.getSubscription();
  if (subscription && (forceRepair || !sameKey(subscription, setup.key))) {
    // Rotate stale endpoints created with a different application server key.
    // Stop delivery to the old endpoint and remove only this account's own row.
    const oldEndpoint = subscription.endpoint;
    const removed = await subscription.unsubscribe();
    if (!removed && await setup.registration.pushManager.getSubscription())
      throw new Error("The browser could not reset its existing push subscription. Close other Prangon tabs, reopen and retry.");
    const { data: { user: owner } } = await supabase.auth.getUser();
    if (owner) await supabase.from("push_subscriptions").delete().eq("user_id", owner.id).eq("endpoint", oldEndpoint);
    subscription = null;
  }
  let created = false;
  if (!subscription) { subscription = await browserSubscription(setup); created = true; }
  if (!sameKey(subscription, setup.key)) {
    if (created) await subscription.unsubscribe().catch(() => {});
    throw new Error("The browser returned a subscription tied to the wrong push key. Clear Prangon's site data and enable notifications again.");
  }
  const { data: authData, error: authError } = await supabase.auth.getUser();
  const user = authData.user;
  if (authError || !user || user.is_anonymous) {
    if (created) await subscription.unsubscribe().catch(() => {});
    throw new Error("Sign in to your Prangon account before enabling push notifications.");
  }
  const persist = async (device: PushSubscription) => {
    const json = device.toJSON();
    const p256dh = json.keys?.p256dh || arrayBufferToBase64(device.getKey("p256dh"));
    const auth = json.keys?.auth || arrayBufferToBase64(device.getKey("auth"));
    if (!p256dh || !auth) throw new Error("The browser returned incomplete push credentials.");
    try {
      const publicBytes = urlBase64ToUint8Array(p256dh);
      const authBytes = urlBase64ToUint8Array(auth);
      if (publicBytes.length !== 65 || authBytes.length !== 16) throw new Error("Invalid credentials");
      await crypto.subtle.importKey("raw", publicBytes, { name: "ECDH", namedCurve: "P-256" }, false, []);
    } catch {
      throw new Error("The browser returned invalid subscription credentials. Repair this device and try again.");
    }
    return supabase.from("push_subscriptions").upsert(
      { user_id: user.id, endpoint: device.endpoint, p256dh, auth, user_agent: navigator.userAgent },
      { onConflict: "endpoint" }
    ).select("id").single();
  };
  let result;
  try { result = await persist(subscription); }
  catch (error) { if (created) await subscription.unsubscribe().catch(() => {}); throw error; }
  if (result.error?.code === "42501" || result.error?.code === "23505") {
    // Different account or stale endpoint; never transfer ownership.
    await subscription.unsubscribe();
    subscription = await browserSubscription(setup);
    created = true;
    if (!sameKey(subscription, setup.key)) {
      await subscription.unsubscribe().catch(() => {});
      throw new Error("The browser returned a subscription tied to the wrong push key.");
    }
    try { result = await persist(subscription); }
    catch (error) { await subscription.unsubscribe().catch(() => {}); throw error; }
  }
  if (result.error || !result.data?.id) {
    if (created) await subscription.unsubscribe().catch(() => {});
    throw new Error(result.error?.code === "42501"
      ? "Prangon's server did not authorize this device registration. Sign out and back in, then retry."
      : "The browser enrolled, but Prangon could not save this device. Please try again.");
  }
  const { error: settingsError } = await supabase.from("user_settings")
    .upsert({ user_id: user.id, notifications_enabled: true }, { onConflict: "user_id" });
  if (settingsError) throw new Error("Device registered, but Prangon could not save your notification preference. Please retry.");
  return true;
};

/** Revoke local device delivery when the account is logged out. */
export const clearLocalPushSubscription = async () => {
  if (!isPushSupported()) return;
  const registration = await navigator.serviceWorker.getRegistration("/");
  const subscription = await registration?.pushManager.getSubscription();
  if (subscription) await subscription.unsubscribe();
};

/** Remove this device's subscription. */
export const unsubscribeFromPush = async () => {
  if (!isPushSupported()) return;
  const registration = await navigator.serviceWorker.getRegistration("/");
  const subscription = await registration?.pushManager.getSubscription();
  if (!subscription) return;
  const { error } = await supabase.from("push_subscriptions").delete().eq("endpoint", subscription.endpoint);
  await subscription.unsubscribe();
  if (error) throw new Error("This device is unsubscribed locally, but Prangon could not remove its server record.");
};

export type PushSubscriptionState = {
  supported: boolean; subscribed: boolean; permission: NotificationPermission;
  reason?: string; setup?: PushSetup; needsRepair?: boolean; deviceId?: string;
};
export const getPushSubscriptionState = async (): Promise<PushSubscriptionState> => {
  if (!isPushSupported()) return { supported: false, subscribed: false, permission: "denied", reason: pushUnsupportedMessage() };
  const permission = Notification.permission;
  if (permission === "denied") return { supported: true, subscribed: false, permission,
    reason: "Notifications are blocked. Allow them from your browser or device settings, then reopen Prangon." };
  try {
    const setup = await preparePushSetup();
    const subscription = await setup.registration.pushManager.getSubscription();
    if (!subscription) return { supported: true, subscribed: false, permission, setup };
    if (!sameKey(subscription, setup.key)) return { supported: true, subscribed: false, permission, setup, needsRepair: true, reason: "This device's push registration uses an old key. Enable notifications to repair it." };
    const { data: { user } } = await supabase.auth.getUser();
    if (!user || user.is_anonymous) return { supported: true, subscribed: false, permission, setup, reason: "Sign in to your Prangon account first." };
    const { data, error } = await supabase.from("push_subscriptions").select("id,p256dh,auth").eq("endpoint", subscription.endpoint).eq("user_id", user.id).maybeSingle();
    if (error) return { supported: true, subscribed: false, permission, setup, needsRepair: true, reason: "Prangon could not verify the device registration. Try enabling notifications again." };
    const localP256dh = arrayBufferToBase64(subscription.getKey("p256dh"));
    const localAuth = arrayBufferToBase64(subscription.getKey("auth"));
    const matches = Boolean(data && localP256dh && localAuth && data.p256dh === localP256dh && data.auth === localAuth);
    return { supported: true, subscribed: matches && permission === "granted", permission, setup, needsRepair: !matches,
      deviceId: matches ? data?.id : undefined,
      reason: !matches ? "This browser's subscription is not synced to your Prangon account. Repair or enable notifications to finish setup." : undefined };
  } catch (error) {
    return { supported: true, subscribed: false, permission, reason: error instanceof Error ? error.message : "Couldn’t check notification setup." };
  }
};

export type PushFailureCode = "vapid_mismatch" | "invalid_jwt" | "provider_auth" | "expired_subscription" |
  "rate_limited" | "provider_unavailable" | "invalid_subscription" | "delivery_error";
export type PushDeliveryResult = { sent: number; failed: number; registered?: number; eligible?: number; disabled?: number; purged?: number; failureCodes?: Partial<Record<PushFailureCode, number>> };

export interface SendPushArgs {
  user_ids: string[] | "all";
  title: string;
  body: string;
  url?: string;
  type?: string;
}

/** Fire-and-forget push dispatch through the edge function. */
export const sendPush = async (args: SendPushArgs) => {
  try {
    const { data, error } = await supabase.functions.invoke("send-push-notification", { body: args });
    if (error) { console.error("[push] send failed", error); return null; }
    return data;
  } catch (e) {
    console.error("[push] send failed", e);
    return null;
  }
};

/** Verify delivery to the current account without notifying anyone else. */
export const sendTestPush = async (deviceId?: string) => {
  if (!deviceId) throw new Error("This device has not been verified. Repair or enable notifications first.");
  const { data, error } = await supabase.functions.invoke("send-push-notification", { body: { test: true, device_id: deviceId } });
  if (error) throw error;
  return data as PushDeliveryResult;
};

/** Activity notifications are derived from trusted inbox rows by the server. */
export const dispatchActivityPush = async (activity: "like" | "comment" | "follow" | "message" | "story", url: string) => {
  try {
    const { error } = await supabase.functions.invoke("send-push-notification", { body: { activity, url } });
    if (error) console.error("[push] activity delivery failed", error);
  } catch (error) {
    console.error("[push] activity delivery failed", error);
  }
};

export const pushPostActivity = (postId: string, _actorId: string, kind: "like" | "comment", _preview?: string) =>
  dispatchActivityPush(kind, `/post/${postId}`);

export const pushNewFollower = (_targetUserId: string, actorId: string) =>
  dispatchActivityPush("follow", `/profile/${actorId}`);

export const pushConversationActivity = (conversationId: string) =>
  dispatchActivityPush("message", `/messages?conversation=${conversationId}`);
