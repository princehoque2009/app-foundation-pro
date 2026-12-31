import { supabase } from "@/integrations/supabase/client";
import { decryptText } from "@/lib/chatCrypto";

const key = (user: string) => `prangon-web-push-preview:${user}`;
export const getWebPreview = (user?: string | null) => {
  try { return !!user && localStorage.getItem(key(user)) === "1"; } catch { return false; }
};
export const setWebPreview = (user: string, value: boolean) => {
  if (value) localStorage.setItem(key(user), "1");
  else localStorage.removeItem(key(user));
};
export const validPushUuid = (value: unknown): value is string =>
  typeof value === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);
const text = (value: unknown, max: number) => typeof value === "string" ? value.replace(/[\u0000-\u001f\u007f]/g, " ").trim().slice(0, max) : "";
interface Context {
  notification_id: string; message_id: string; conversation_id: string; recipient_id: string;
  sender_id: string; is_group: boolean; sender_name: string; group_name: string | null;
  content: string | null; media_type: string | null;
}
const loadContext = async (id: string, actor: string): Promise<Context | null> => {
  const { data, error } = await (supabase.rpc as any)("get_native_chat_notification_context", { p_notification_id: id });
  if (error || !data || data.notification_id !== id || data.recipient_id !== actor ||
      !validPushUuid(data.message_id) || !validPushUuid(data.conversation_id) ||
      !validPushUuid(data.sender_id) || typeof data.is_group !== "boolean") return null;
  return data as Context;
};
// Local-only chat privacy options do not sync to the backend. Do not reveal
// text or act on a hidden/locked/locally cleared or disappearing direct chat.
const locallyPrivate = (ctx: Context, actor: string) => {
  if (ctx.is_group) return false;
  try {
    const hidden = JSON.parse(localStorage.getItem(`chat_hidden_${actor}`) || "[]");
    const flags = JSON.parse(localStorage.getItem(`chat_flags_${actor}_${ctx.sender_id}`) || "{}");
    return (Array.isArray(hidden) && hidden.includes(ctx.message_id)) || flags.locked === true ||
      !!localStorage.getItem(`chat_cleared_${ctx.conversation_id}_${actor}`) ||
      Number(localStorage.getItem(`disappearing_${ctx.conversation_id}`) || 0) > 0;
  } catch { return true; }
};
const contextUrl = (context: Context) => context.is_group
  ? `/groups/${context.conversation_id}?message=${context.message_id}`
  : `/messages?conversation=${context.conversation_id}&message=${context.message_id}`;
const attachmentLabel = (kind: string | null) => ({ image: "Photo", video: "Video", audio: "Voice message", file: "Attachment" }[kind || ""] || "New message");

/** Never transfers a JWT, refresh token or ciphertext to the worker. Only a live
 * authenticated same-origin controlled page resolves an exact notice. Closed
 * tabs use the worker's generic alert. The user's preview setting is local. */
export const installRichWebPush = (currentActor: () => string | null | undefined) => {
  if (!("serviceWorker" in navigator)) return () => {};
  let active = true;
  const handle = (event: MessageEvent) => {
    const source = event.source as ServiceWorker | null;
    if (!source || source.scriptURL !== new URL("/sw.js", location.origin).href ||
        source !== navigator.serviceWorker.controller || !event.ports?.[0]) return;
    const port = event.ports[0];
    const request = event.data;
    const finish = (response: object) => { try { port.postMessage(response); } catch {} finally { port.close(); } };
    const actor = currentActor();
    if (!active || !actor || !request || !validPushUuid(request.notificationId) ||
        !["prangon-message-preview", "prangon-message-like"].includes(request.type)) { finish({ ok: false }); return; }
    const preview = request.type === "prangon-message-preview";
    // Do not inspect any private message on hidden pages for preview, or opted-out pages.
    if (preview && (document.visibilityState !== "visible" || !getWebPreview(actor))) { finish({ ok: false }); return; }
    void (async () => {
      try {
        const stillCurrent = async () => active && currentActor() === actor &&
          (await supabase.auth.getSession()).data.session?.user.id === actor;
        if (!(await stillCurrent())) { finish({ ok: false }); return; }
        const ctx = await loadContext(request.notificationId, actor);
        if (!ctx || locallyPrivate(ctx, actor) || !(await stillCurrent())) { finish({ ok: false }); return; }
        if (!preview) {
          // Idempotent server RPC; never automatically act on a URL parameter.
          const { data, error } = await (supabase.rpc as any)("like_native_chat_notification", { p_notification_id: ctx.notification_id });
          finish({ ok: !error && data === true && await stillCurrent() });
          return;
        }
        const plaintext = typeof ctx.content === "string" ? await decryptText(ctx.conversation_id, ctx.content) : "";
        if (!(await stillCurrent()) || document.visibilityState !== "visible" || !getWebPreview(actor) || locallyPrivate(ctx, actor)) { finish({ ok: false }); return; }
        finish({ ok: true, title: text(ctx.sender_name, 100) || "Prangon member",
          body: (ctx.is_group ? `${text(ctx.group_name, 60) || "Group"}: ` : "") + (text(plaintext, 160) || attachmentLabel(ctx.media_type)),
          url: contextUrl(ctx) });
      } catch { finish({ ok: false }); }
    })();
  };
  navigator.serviceWorker.addEventListener("message", handle);
  return () => { active = false; navigator.serviceWorker.removeEventListener("message", handle); };
};

/** Clear preview-bearing OS notifications on sign-out, account switch or disable. */
export const clearWebMessageNotifications = async () => {
  if (!("serviceWorker" in navigator)) return;
  const registration = await navigator.serviceWorker.getRegistration("/");
  if (!registration) return;
  for (const notice of await registration.getNotifications()) {
    if (notice.data?.type === "message") notice.close();
  }
};
