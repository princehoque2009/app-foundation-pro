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

  const title = payload.title || "Prangon";
  const options = {
    body: payload.body || "You have a new notification",
    icon: payload.icon || "/pwa-icon-192.png",
    badge: "/pwa-icon-192.png",
    ...(payload.tag ? { tag: payload.tag } : {}),
    vibrate: [180, 80, 180],
    data: { url: payload.url || "/notifications", ...(payload.data || {}) },
  };

  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  let targetUrl = "/notifications";
  try {
    const url = new URL(event.notification.data?.url || "/notifications", self.location.origin);
    if (url.origin === self.location.origin) targetUrl = url.pathname + url.search + url.hash;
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
