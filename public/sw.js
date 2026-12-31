/* Prangon push service worker. No app-shell caching. Private message previews
   are resolved only by a live opted-in page; no background JWT, key or cipher. */
self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => event.waitUntil(self.clients.claim()));

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const safeTarget = (value) => {
  try {
    const url = new URL(value || "/notifications", self.location.origin);
    return url.origin === self.location.origin ? url : new URL("/notifications", self.location.origin);
  } catch { return new URL("/notifications", self.location.origin); }
};
const askPage = async (type, id, visibleOnly) => {
  if (!UUID.test(id || "")) return null;
  const clients = await self.clients.matchAll({ type: "window" });
  const client = clients.find(c => new URL(c.url).origin === self.location.origin && (!visibleOnly || c.visibilityState === "visible"));
  if (!client) return null;
  return new Promise(resolve => {
    const channel = new MessageChannel();
    let settled = false;
    const finish = value => {
      if (settled) return;
      settled = true;
      clearTimeout(timer); channel.port1.close(); resolve(value);
    };
    const timer = setTimeout(() => finish(null), 2200);
    channel.port1.onmessage = event => finish(event.data?.ok === true ? event.data : null);
    try { client.postMessage({ type, notificationId: id }, [channel.port2]); } catch { finish(null); }
  });
};
self.addEventListener("push", event => {
  let payload = {};
  if (event.data) {
    try { payload = event.data.json(); }
    catch { payload = { title: "Prangon", body: event.data.text() }; }
  }
  if (!payload || typeof payload !== "object") payload = {};
  event.waitUntil((async () => {
    const isCall = payload.type === "incoming_call";
    const isMessage = payload.type === "message";
    const expiresAt = typeof payload.expiresAt === "number" ? payload.expiresAt : null;
    const expired = isCall && expiresAt !== null && expiresAt <= Date.now();
    const notificationId = UUID.test(payload.notificationId || "") ? payload.notificationId : null;
    // Legacy/direct admin messages retain generic fallback; exact context only
    // exists for a trusted server-generated mapped notification.
    const preview = isMessage && notificationId ? await askPage("prangon-message-preview", notificationId, true) : null;
    const target = safeTarget(preview?.url || payload.url);
    const exact = UUID.test(target.searchParams.get("message") || "");
    const actions = [];
    if (isCall && !expired && payload.tag) actions.push({ action: "open-call", title: "Open call" });
    if (isMessage && exact) {
      if (preview && notificationId) actions.push({ action: "like-message", title: "Like 👍" });
      actions.push({ action: "reply-message", title: "Reply" });
    }
    // The OS may ignore actions or expose fewer buttons.
    const maxActions = typeof Notification !== "undefined" && typeof Notification.maxActions === "number" ? Notification.maxActions : actions.length;
    const title = expired ? "Missed call" : preview?.title || (isMessage ? "New message" : payload.title || "Prangon");
    const body = expired ? "Open Prangon to see the missed call." : isMessage
      ? preview?.body || "Open Prangon to read your new message."
      : payload.body || "You have a new notification";
    const options = {
      body, icon: "/pwa-icon-192.png", badge: "/pwa-icon-192.png",
      ...(payload.tag ? { tag: payload.tag } : {}),
      vibrate: isCall && !expired ? [300, 120, 300, 120, 300] : [180, 80, 180],
      ...(isCall && !expired && payload.tag ? { renotify: true } : {}),
      ...(maxActions > 0 && actions.length ? { actions: actions.slice(0, maxActions) } : {}),
      data: { url: target.pathname + target.search + target.hash, type: payload.type, expiresAt, notificationId },
    };
    await self.registration.showNotification(title, options);
  })());
});
self.addEventListener("notificationclick", event => {
  event.notification.close();
  event.waitUntil((async () => {
    const data = event.notification.data || {};
    const target = safeTarget(data.url);
    if (data.type === "incoming_call" && typeof data.expiresAt === "number" && data.expiresAt <= Date.now()) target.searchParams.delete("call");
    if (data.type === "message" && event.action === "like-message" && UUID.test(data.notificationId || "")) {
      // Only a trusted OS click can invoke this, never a URL. Server verifies
      // exact actor/recipient and uses an idempotent insert. If there is no
      // active page, or it fails, simply open the exact message.
      if (await askPage("prangon-message-like", data.notificationId, false)) return;
    }
    if (data.type === "message" && event.action === "reply-message" && UUID.test(target.searchParams.get("message") || "")) target.searchParams.set("reply", "1");
    const targetUrl = target.pathname + target.search + target.hash;
    const allClients = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
    for (const client of allClients) {
      if (new URL(client.url).origin === self.location.origin && "navigate" in client) {
        try { const navigated = await client.navigate(targetUrl); if (navigated) { await navigated.focus(); return; } } catch {}
      }
    }
    await self.clients.openWindow(targetUrl);
  })());
});
