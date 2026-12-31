import { createClient } from "npm:@supabase/supabase-js@2";
import { corsHeaders } from "npm:@supabase/supabase-js@2/cors";
import webpush from "npm:web-push@3.6.7";
import { createECDH } from "node:crypto";
import { Buffer } from "node:buffer";

// Never hard-code a public key independently of the deployed private key.
const VAPID_PRIVATE_KEY = (Deno.env.get("VAPID_PRIVATE_KEY") ?? "").trim();
const getVapidPublicKey = () => {
  if (!/^[A-Za-z0-9_-]{43}$/.test(VAPID_PRIVATE_KEY)) return null;
  try {
    const privateBytes = Buffer.from(VAPID_PRIVATE_KEY, "base64url");
    if (privateBytes.length !== 32 || privateBytes.toString("base64url") !== VAPID_PRIVATE_KEY) return null;
    const ecdh = createECDH("prime256v1");
    ecdh.setPrivateKey(privateBytes);
    return ecdh.getPublicKey(undefined, "uncompressed").toString("base64url");
  } catch { return null; }
};
const VAPID_SUBJECT = "mailto:princehoque2025@gmail.com";
const safeUrl = (url: unknown): string => typeof url === "string" && url.length <= 500 &&
  /^\/(?![\/\\])/.test(url) ? url : "/notifications";
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const activityTypes: Record<string, string[]> = {
  like: ["like"], comment: ["comment", "comment_reply", "mention"],
  follow: ["follow", "friend_request", "friend_accept"], message: ["message"],
  story: ["story_reaction"],
};

// Classify provider responses without ever returning/logging raw bodies,
// endpoint URLs, authorization headers, or subscription credentials.
type FailureCode = "vapid_mismatch" | "invalid_jwt" | "provider_auth" | "expired_subscription" |
  "rate_limited" | "provider_unavailable" | "invalid_subscription" | "delivery_error";
const classifyFailure = (error: unknown): FailureCode => {
  const e = error as { statusCode?: number; body?: unknown };
  const status = e?.statusCode;
  const body = typeof e?.body === "string" ? e.body.slice(0, 2048).toLowerCase() : "";
  if (status === 404 || status === 410) return "expired_subscription";
  if (status === 401 || status === 403) {
    if (/vapid credentials[^\n]*(do not correspond|do not match|mismatch)|vapid[^\n]*(mismatch|different key)|sender_id_mismatch|mismatchsenderid/.test(body))
      return "vapid_mismatch";
    if (/invalid jwt|badjwttoken|jwt[^\n]*(invalid|expired|signature)|invalid[^\n]*jwt/.test(body))
      return "invalid_jwt";
    return "provider_auth";
  }
  if (status === 429) return "rate_limited";
  if (status && status >= 500) return "provider_unavailable";
  if (status === 400) return "invalid_subscription";
  return "delivery_error";
};
const getProvider = (endpoint: string) => {
  try {
    const host = new URL(endpoint).hostname;
    if (host === "fcm.googleapis.com" || host === "android.googleapis.com") return "fcm";
    if (host === "updates.push.services.mozilla.com" || host.endsWith(".push.services.mozilla.com")) return "mozilla";
    if (host === "web.push.apple.com" || host.endsWith(".push.apple.com")) return "apple";
    if (host.endsWith(".notify.windows.com")) return "windows";
  } catch { /* no raw endpoint output */ }
  return "other";
};

// Validate the actual web-push library's signing path in the deployed Deno
// runtime without sending a push or accessing any account/device.
const verifyVapidSigning = async (publicKey: string) => {
  try {
    const origin = "https://fcm.googleapis.com";
    const headers = webpush.getVapidHeaders(origin, VAPID_SUBJECT, publicKey, VAPID_PRIVATE_KEY, "aes128gcm");
    const authorization = headers.Authorization;
    const match = authorization?.match(/^vapid t=([^,]+),\s*k=(.+)$/i);
    if (!match || match[2] !== publicKey) return { valid: false, code: "authorization_format" };
    const parts = match[1].split(".");
    if (parts.length !== 3) return { valid: false, code: "jwt_format" };
    const header = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
    const claims = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    const now = Math.floor(Date.now() / 1000);
    if (header.alg !== "ES256" || claims.aud !== origin || claims.sub !== VAPID_SUBJECT ||
      typeof claims.exp !== "number" || claims.exp <= now || claims.exp > now + 86400)
      return { valid: false, code: "jwt_claims" };
    const key = await crypto.subtle.importKey("raw", Uint8Array.from(Buffer.from(publicKey, "base64url")), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
    const valid = await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key,
      Uint8Array.from(Buffer.from(parts[2], "base64url")), new TextEncoder().encode(parts[0] + "." + parts[1]));
    return { valid, code: valid ? "ok" : "jwt_signature" };
  } catch { return { valid: false, code: "signing_error" }; }
};

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  const json = (payload: unknown, status = 200) =>
    new Response(JSON.stringify(payload), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });

  // Public key discovery does not expose private material or permit delivery.
  if (req.method === "GET") {
    const publicKey = getVapidPublicKey();
    if (!publicKey) return json({ error: "Push service is not configured", code: "PUSH_CONFIG_INVALID" }, 503);
    if (new URL(req.url).searchParams.get("diagnostics") === "1")
      return json({ vapidSigning: await verifyVapidSigning(publicKey) });
    return json({ publicKey });
  }
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
    const authHeader = req.headers.get("Authorization") ?? "";
    const token = authHeader.replace(/^Bearer /i, "");
    if (!token) return json({ error: "Unauthorized" }, 401);
    const authClient = createClient(supabaseUrl, Deno.env.get("SUPABASE_ANON_KEY")!);
    const { data: userData, error: userErr } = await authClient.auth.getUser(token);
    if (userErr || !userData.user || userData.user.is_anonymous) return json({ error: "Unauthorized" }, 401);
    const caller = userData.user.id;
    const body = await req.json().catch(() => null);
    if (!body) return json({ error: "Invalid JSON body" }, 400);
    const publicKey = getVapidPublicKey();
    if (!publicKey) return json({ error: "Push service is not configured", code: "PUSH_CONFIG_INVALID" }, 503);
    if (body.config === true) return json({ publicKey });
    webpush.setVapidDetails(VAPID_SUBJECT, publicKey, VAPID_PRIVATE_KEY);
    const admin = createClient(supabaseUrl, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);

    type Delivery = { userIds: string[] | "all"; title: string; body: string; url: string; type: string; tag?: string; deviceId?: string };
    const deliveries: Delivery[] = [];

    if (body.test === true) {
      // Test buttons can only send the signed-in user a fixed test message.
      if (body.device_id !== undefined && (typeof body.device_id !== "string" || !uuid.test(body.device_id)))
        return json({ error: "Invalid device" }, 400);
      deliveries.push({ userIds: [caller], title: "Prangon notifications", body: "Push notifications are working!", url: "/notifications", type: "test", deviceId: body.device_id });
    } else if (typeof body.activity === "string" && Object.hasOwn(activityTypes, body.activity)) {
      // For social activity, clients may not choose recipients or message text.
      // Only recent notifications generated by trusted DB triggers can dispatch.
      const url = safeUrl(body.url);
      if (url !== body.url) return json({ error: "Invalid activity URL" }, 400);
      const { data: rows, error } = await admin.from("notifications")
        .select("id,user_id,title,message,action_url,type")
        .eq("from_user_id", caller).eq("action_url", url)
        .in("type", activityTypes[body.activity])
        .gte("created_at", new Date(Date.now() - 120_000).toISOString())
        .order("created_at", { ascending: false }).limit(50);
      if (error) throw error;
      const { data: actor } = await admin.from("profiles").select("display_name,username").eq("id", caller).maybeSingle();
      const name = actor?.display_name || actor?.username || "Someone";
      for (const row of rows || []) {
        const { error: claimError } = await admin.from("notification_push_claims").insert({ notification_id: row.id });
        if (claimError?.code === "23505") continue;
        if (claimError) throw claimError;
        deliveries.push({ userIds: [row.user_id], title: row.title, body: `${name} ${row.message.replace(/^Someone /, "")}`,
          url: safeUrl(row.action_url), type: row.type, tag: row.id });
      }
    } else {
      // Arbitrary message content and broadcast delivery are for staff only.
      const { data: roles, error: roleErr } = await admin.from("user_roles").select("role").eq("user_id", caller);
      if (roleErr) throw roleErr;
      if (!roles?.some(r => ["admin", "moderator", "advisor", "support", "COO"].includes(r.role)))
        return json({ error: "Forbidden" }, 403);
      const { user_ids, title, body: message, url, type } = body;
      if (typeof title !== "string" || !title.trim() || title.length > 200 ||
          typeof message !== "string" || !message.trim() || message.length > 1000)
        return json({ error: "Invalid title or body" }, 400);
      if (user_ids !== "all" && (!Array.isArray(user_ids) || user_ids.some(id => typeof id !== "string" || !uuid.test(id))))
        return json({ error: "Invalid recipients" }, 400);
      deliveries.push({ userIds: user_ids, title, body: message, url: safeUrl(url), type: typeof type === "string" ? type : "system" });
    }

    let sent = 0, failed = 0, registered = 0, eligible = 0, disabledCount = 0;
    const stale: string[] = [];
    const failureCodes: Partial<Record<FailureCode, number>> = {};
    for (const delivery of deliveries) {
      if (delivery.userIds !== "all" && delivery.userIds.length === 0) continue;
      let query = admin.from("push_subscriptions").select("id,endpoint,p256dh,auth,user_id");
      if (delivery.userIds !== "all") query = query.in("user_id", delivery.userIds);
      if (delivery.deviceId) query = query.eq("id", delivery.deviceId);
      const { data: subs, error: subErr } = await query;
      if (subErr) throw subErr;
      if (!subs?.length) continue;
      registered += subs.length;
      const ids = [...new Set(subs.map(s => s.user_id))];
      const { data: settings, error: settingsErr } = await admin.from("user_settings")
        .select("user_id").in("user_id", ids).eq("notifications_enabled", false);
      if (settingsErr) throw settingsErr;
      const disabled = new Set((settings || []).map(s => s.user_id));
      const payload = JSON.stringify({ title: delivery.title, body: delivery.body,
        url: delivery.url, type: delivery.type, tag: delivery.tag });
      const activeSubscriptions = subs.filter(s => !disabled.has(s.user_id));
      eligible += activeSubscriptions.length;
      disabledCount += subs.length - activeSubscriptions.length;
      await Promise.all(activeSubscriptions.map(async sub => {
        try {
          await webpush.sendNotification({ endpoint: sub.endpoint, keys: { p256dh: sub.p256dh, auth: sub.auth } }, payload);
          sent++;
        } catch (err) {
          failed++;
          const status = (err as { statusCode?: number }).statusCode;
          const code = classifyFailure(err);
          failureCodes[code] = (failureCodes[code] ?? 0) + 1;
          if (code === "expired_subscription") stale.push(sub.id);
          console.error("[push] provider refusal", { provider: getProvider(sub.endpoint), status: status ?? null, code });
        }
      }));
    }
    if (stale.length) await admin.from("push_subscriptions").delete().in("id", stale);
    return json({ sent, failed, registered, eligible, disabled: disabledCount, purged: stale.length, failureCodes });
  } catch (e) {
    console.error("[send-push-notification]", e);
    return json({ error: "Push delivery failed" }, 500);
  }
});
