import { isNativeAndroid } from "@/lib/platform";

/** The package serves its own signed app assets at one HTTPS origin. The
 * native host transfers a private MessagePort only to the main document.
 * No JS interfaces on remote pages, wildcard iframe handoffs, or storage. */
const ORIGIN = "https://appassets.androidplatform.net";
const HELLO = "prangon-native-v1";
type Listener = (event: Record<string, unknown>) => void;
type Pending = { resolve: (value: unknown) => void; reject: (error: Error) => void; timer: ReturnType<typeof setTimeout> };
const isRecord = (value: unknown): value is Record<string, unknown> => !!value && typeof value === "object" && !Array.isArray(value);
const trusted = isNativeAndroid && typeof window !== "undefined" && window.top === window && location.origin === ORIGIN;
let port: MessagePort | null = null;
let resolvePort: (p: MessagePort) => void;
const ready = new Promise<MessagePort>(resolve => { resolvePort = resolve; });
const pending = new Map<string, Pending>();
const listeners = new Set<Listener>();
const maxMessage = 128 * 1024;
export const nativeUuid = (value: unknown): value is string =>
  typeof value === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);
const safeMessage = (value: unknown) => {
  if (!isRecord(value) && typeof value !== "string") return "Android request failed. Please try again.";
  const message = typeof value === "string" ? value : value.message;
  if (typeof message !== "string" || message.length > 240 || /bearer\s|(?:access|refresh)[ _-]?token|eyJ[A-Za-z0-9_-]{10,}/i.test(message))
    return "Android request failed. Please try again.";
  return message.replace(/[\u0000-\u001f\u007f]/g, " ");
};

export class NativeBridgeError extends Error {
  constructor(message: string) { super(message); this.name = "NativeBridgeError"; }
}
const processMessage = (event: MessageEvent) => {
  if (typeof event.data !== "string" || event.data.length > maxMessage) return;
  let json: unknown;
  try { json = JSON.parse(event.data); } catch { return; }
  if (!isRecord(json)) return;
  if (typeof json.id === "string" && typeof json.ok === "boolean") {
    const p = pending.get(json.id);
    if (!p) return;
    pending.delete(json.id); clearTimeout(p.timer);
    if (json.ok) p.resolve(json.result); else p.reject(new NativeBridgeError(safeMessage(json.error)));
    return;
  }
  if (json.event === "session" || json.event === "navigate") {
    for (const listener of listeners) { try { listener(json); } catch {} }
  }
};
if (trusted) window.addEventListener("message", event => {
  // Android's system-origin postWebMessage may report an empty origin/source.
  // The package's exact top-level HTTPS origin and native explicit targetOrigin
  // are mandatory. Accept exactly one transferred port for this document.
  if (port || event.data !== HELLO || event.ports.length !== 1 ||
      (event.origin !== "" && event.origin !== ORIGIN && !(event.origin === "null" && event.source === null)) || (event.source && event.source !== window)) return;
  port = event.ports[0];
  port.onmessage = processMessage;
  port.start();
  resolvePort(port);
});
const timeout = <T,>(promise: Promise<T>, ms: number, message: string): Promise<T> => new Promise((resolve, reject) => {
  const t = setTimeout(() => reject(new NativeBridgeError(message)), ms);
  promise.then(value => { clearTimeout(t); resolve(value); }, error => { clearTimeout(t); reject(error); });
});
export const nativeRequest = async <T = unknown>(method: string, args: Record<string, unknown> = {}, ms = 30000): Promise<T> => {
  if (!trusted) throw new NativeBridgeError("Android services are not available in this page.");
  if (!["session/get","login","signup","logout","refresh","getUser","updateUser","verifyRecovery","recovery/request","push/settings","push/status","push/enable","push/disable","ui/theme","share"].includes(method))
    throw new NativeBridgeError("Unsupported Android operation.");
  const p = await timeout(ready, 10000, "Couldn't connect to Prangon's Android services. Close and reopen the app.");
  if (pending.size >= 64) throw new NativeBridgeError("Too many Android requests. Please retry.");
  const id = crypto.randomUUID();
  const wire = JSON.stringify({id, method, args});
  if (wire.length > maxMessage) throw new NativeBridgeError("Android request is too large.");
  return new Promise<T>((resolve, reject) => {
    const timer = setTimeout(() => {pending.delete(id);reject(new NativeBridgeError("Android request timed out. Please try again."));}, ms);
    pending.set(id, { resolve: value => resolve(value as T), reject, timer });
    try { p.postMessage(wire); } catch {clearTimeout(timer);pending.delete(id);reject(new NativeBridgeError("Couldn't reach Android services."));}
  });
};
export const onNativeEvent = (listener: Listener) => {
  if (trusted) listeners.add(listener);
  return () => { listeners.delete(listener); };
};

/** Do not turn arbitrary external URL parameters into privileged app navigation.
 * A trusted native recipient is independently checked by the React auth owner. */
export const authorizedNativePath = (raw: unknown): string | null => {
  if (typeof raw !== "string" || raw.length > 600 || !raw.startsWith("/") || raw.startsWith("//") || raw.includes("\\") || raw.includes("#") || /[\u0000-\u001f]/.test(raw)) return null;
  try {
    const url = new URL(raw, ORIGIN);
    if (url.origin !== ORIGIN || url.username || url.password) return null;
    const path = url.pathname;
    const segments = path.split("/").filter(Boolean);
    const params = [...url.searchParams.keys()];
    if (new Set(params).size !== params.length) return null;
    if (path === "/notifications" && params.length === 0) return path;
    if (path === "/messages" && params.every(key => ["conversation","friend","message","call","group"].includes(key) && nativeUuid(url.searchParams.get(key)))) {
      if (url.searchParams.has("call") && !url.searchParams.has("friend") && !url.searchParams.has("conversation")) return null;
      return path+url.search;
    }
    if (segments.length === 2 && ["post","profile","groups"].includes(segments[0]) && nativeUuid(segments[1]) && (params.length===0 || (segments[0]==="groups" && params.length===1 && params[0]==="message" && nativeUuid(url.searchParams.get("message"))))) return path+url.search;
    if (path === "/circles" && (params.length===0 || (params.length===1 && params[0]==="circle" && nativeUuid(url.searchParams.get("circle"))))) return path+url.search;
  } catch {}
  return null;
};
export type NativeNavigation = { path: string; recipientId: string };
let queuedNavigation: NativeNavigation | null = null;
const navigationListeners = new Set<() => void>();
onNativeEvent(event => {
  if (event.event !== "navigate" || !nativeUuid(event.recipientId)) return;
  const path = authorizedNativePath(event.path);
  if (!path) return;
  queuedNavigation = {path, recipientId:event.recipientId};
  for (const listener of navigationListeners) listener();
});
export const consumeNativeNavigation = (actor: string): string | null => {
  if (!queuedNavigation) return null;
  const current = queuedNavigation; queuedNavigation = null;
  return current.recipientId === actor ? current.path : null;
};
export const clearNativeNavigation = () => { queuedNavigation = null; };
export const subscribeNativeNavigation = (listener: () => void) => {
  navigationListeners.add(listener);
  return () => { navigationListeners.delete(listener); };
};
