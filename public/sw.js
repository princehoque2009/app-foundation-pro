/* Prangon push service worker.
   Handles Web Push delivery only — no app-shell/offline caching. */

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => event.waitUntil(self.clients.claim()));

self.addEventListener("push", (event) => {
  let payload = {};
  if (event.data) {
    try {
      payload = event.data.json();
    } catch (e) {
      payload = { title: "Prangon", body: event.data.text() };
    }
  }

  const isCall = payload.type === "incoming_call";
  const expiresAt = typeof payload.expiresAt === "number" ? payload.expiresAt : null;
  const expired = isCall && expiresAt !== null && expiresAt <= Date.now();
  const title = expired ? "Missed call" : payload.title || "Prangon";
  const options = {
    body: expired ? "Open Prangon to see the missed call." : payload.body || "You have a new notification",
    icon: payload.icon || "/pwa-icon-192.png",
    badge: "/pwa-icon-192.png",
    ...(payload.tag ? { tag: payload.tag } : {}),
    vibrate: isCall && !expired ? [300, 120, 300, 120, 300] : [180, 80, 180],
    ...(isCall && !expired && payload.tag ? { renotify: true, actions: [{ action: "open-call", title: "Open call" }] } : {}),
    data: { url: payload.url || "/notifications", type: payload.type, expiresAt },
  };

  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  let targetUrl = "/notifications";
  try {
    const url = new URL(event.notification.data?.url || "/notifications", self.location.origin);
    if (url.origin === self.location.origin) {
      if (event.notification.data?.type === "incoming_call" &&
          typeof event.notification.data.expiresAt === "number" &&
          event.notification.data.expiresAt <= Date.now()) url.searchParams.delete("call");
      targetUrl = url.pathname + url.search + url.hash;
    }
  } catch {}

  event.waitUntil(
    (async () => {
      const allClients = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
      for (const client of allClients) {
        if (new URL(client.url).origin === self.location.origin && "navigate" in client) {
          try {
            const navigated = await client.navigate(targetUrl);
            if (navigated) { await navigated.focus(); return; }
          } catch {}
        }
      }
      await self.clients.openWindow(targetUrl);
    })()
  );
});
