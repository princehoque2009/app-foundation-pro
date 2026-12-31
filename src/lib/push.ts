import { supabase } from "@/integrations/supabase/client";

export const VAPID_PUBLIC_KEY =
  "BDRsXC-fRKqFUVZ9w6d_WjNn7GAzy4TCEbBYOh8HhzjBtcPJ05N6e8v7egQjdFi3cddl1ajh5qHCWWDNxEvpEx0";

const urlBase64ToUint8Array = (base64String: string) => {
  const padding = "=".repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, "+").replace(/_/g, "/");
  const raw = window.atob(base64);
  const output = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; ++i) output[i] = raw.charCodeAt(i);
  return output;
};

export const isPushSupported = () =>
  typeof window !== "undefined" &&
  "serviceWorker" in navigator &&
  "PushManager" in window &&
  "Notification" in window;

export const registerPushServiceWorker = async () => {
  if (!isPushSupported()) return null;
  return navigator.serviceWorker.register("/sw.js", { scope: "/" });
};

const arrayBufferToBase64 = (buffer: ArrayBuffer | null) => {
  if (!buffer) return "";
  const bytes = new Uint8Array(buffer);
  let binary = "";
  bytes.forEach((b) => (binary += String.fromCharCode(b)));
  return window.btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

/** Ask permission, subscribe the device and persist the subscription. */
export const subscribeToPush = async (): Promise<boolean> => {
  if (!isPushSupported()) return false;

  const permission = await Notification.requestPermission();
  if (permission !== "granted") return false;

  const registered = await registerPushServiceWorker();
  if (!registered) return false;
  const registration = await navigator.serviceWorker.ready;

  const { data: authData } = await supabase.auth.getUser();
  const userId = authData.user?.id;
  if (!userId) return false;

  const createSubscription = () => registration.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: urlBase64ToUint8Array(VAPID_PUBLIC_KEY),
  });
  let subscription = await registration.pushManager.getSubscription() || await createSubscription();
  const persist = async (device: PushSubscription) => {
    const json = device.toJSON();
    const p256dh = json.keys?.p256dh || arrayBufferToBase64(device.getKey("p256dh"));
    const auth = json.keys?.auth || arrayBufferToBase64(device.getKey("auth"));
    if (!p256dh || !auth) throw new Error("Missing push keys");
    return supabase.from("push_subscriptions").upsert(
      { user_id: userId, endpoint: device.endpoint, p256dh, auth, user_agent: navigator.userAgent },
      { onConflict: "endpoint" }
    );
  };
  let { error } = await persist(subscription);
  if (error?.code === "42501" || error?.code === "23505") {
    // A different account previously used this browser. Do not transfer its
    // subscription: unregister that endpoint and create a new one.
    await subscription.unsubscribe();
    subscription = await createSubscription();
    ({ error } = await persist(subscription));
  }
  if (error) {
    await subscription.unsubscribe();
    throw error;
  }
  return true;
};

/** Revoke local device delivery when the account is logged out. */
export const clearLocalPushSubscription = async () => {
  if (!isPushSupported()) return;
  const registration = await navigator.serviceWorker.getRegistration("/sw.js");
  const subscription = await registration?.pushManager.getSubscription();
  if (subscription) await subscription.unsubscribe();
};

/** Remove this device's subscription. */
export const unsubscribeFromPush = async () => {
  if (!isPushSupported()) return;
  const registration = await navigator.serviceWorker.getRegistration("/sw.js");
  const subscription = await registration?.pushManager.getSubscription();
  if (!subscription) return;
  const endpoint = subscription.endpoint;
  const { error } = await supabase.from("push_subscriptions").delete().eq("endpoint", endpoint);
  await subscription.unsubscribe();
  if (error) throw error;
};

export const getPushSubscriptionState = async () => {
  if (!isPushSupported()) return { supported: false, subscribed: false, permission: "denied" as NotificationPermission };
  const registration = await navigator.serviceWorker.getRegistration("/sw.js");
  const subscription = await registration?.pushManager.getSubscription();
  const { data: { user } } = await supabase.auth.getUser();
  const { data } = subscription && user ? await supabase.from("push_subscriptions").select("id").eq("endpoint", subscription.endpoint).eq("user_id", user.id).maybeSingle() : { data: null };
  return { supported: true, subscribed: !!data && Notification.permission === "granted", permission: Notification.permission };
};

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
export const sendTestPush = async () => {
  const { data, error } = await supabase.functions.invoke("send-push-notification", { body: { test: true } });
  if (error) throw error;
  return data as { sent: number; failed: number };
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
