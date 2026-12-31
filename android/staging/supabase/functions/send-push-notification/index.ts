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
    const parsed = new URL(endpoint);
    if (parsed.protocol !== "https:" || parsed.username || parsed.password || parsed.port) return "other";
    const host = parsed.hostname;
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
    const body = await req.json().catch(() => null);
    if (!body || typeof body !== "object") return json({ error: "Invalid JSON body" }, 400);
    const publicKey = getVapidPublicKey();
    if (!publicKey) return json({ error: "Push service is not configured", code: "PUSH_CONFIG_INVALID" }, 503);
    const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
    const admin = createClient(supabaseUrl, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
    webpush.setVapidDetails(VAPID_SUBJECT, publicKey, VAPID_PRIVATE_KEY);

    type Job = { notification_id: string; attempt: number; recipient_id: string; sender_id: string | null;
      notification_type: string; title: string; message: string; action_url: string | null };
    type Delivery = { userIds: string[] | "all"; title: string; body: string; url: string; type: string; tag?: string;
      deviceId?: string; job?: Job; ttl?: number; expiresAt?: number };
    const deliveries: Delivery[] = [];
    let jobs: Job[] = [];

    if (body.background === true) {
      // Only a short-lived signed proof enters pg_net headers. The Vault
      // signing secret remains in the DB. One-time verification is in RPC.
      const token = req.headers.get("X-Prangon-Dispatch");
      if (!token || !/^v1\.[0-9]{10}\.[a-f0-9]{32}\.[a-f0-9]{64}$/.test(token)) return json({ error: "Unauthorized" }, 401);
      const { data, error } = await admin.rpc("claim_notification_push_jobs", { p_dispatch_token: token, p_limit: 20 });
      if (error?.code === "42501") return json({ error: "Forbidden" }, 403);
      if (error) throw error;
      jobs = (data || []) as Job[];
    } else {
      const authHeader = req.headers.get("Authorization") ?? "";
      const token = authHeader.replace(/^Bearer /i, "");
      if (!token) return json({ error: "Unauthorized" }, 401);
      const authClient = createClient(supabaseUrl, Deno.env.get("SUPABASE_ANON_KEY")!);
      const { data: userData, error: userErr } = await authClient.auth.getUser(token);
      if (userErr || !userData.user || userData.user.is_anonymous) return json({ error: "Unauthorized" }, 401);
      const caller = userData.user.id;
      if (body.config === true) return json({ publicKey });

      if (body.test === true) {
        if (body.device_id !== undefined && (typeof body.device_id !== "string" || !uuid.test(body.device_id)))
          return json({ error: "Invalid device" }, 400);
        deliveries.push({ userIds: [caller], title: "Prangon notifications", body: "Push notifications are working!", url: "/notifications", type: "test", deviceId: body.device_id });
      } else if (typeof body.activity === "string" && Object.hasOwn(activityTypes, body.activity)) {
        // Legacy/current clients can wake the same durable queue after a
        // genuine social action. This never grants arbitrary recipient/content.
        const url = safeUrl(body.url);
        if (url !== body.url) return json({ error: "Invalid activity URL" }, 400);
        const { data: rows, error } = await admin.from("notifications").select("id")
          .eq("from_user_id", caller).eq("action_url", url).in("type", activityTypes[body.activity])
          .gte("created_at", new Date(Date.now() - 120_000).toISOString()).order("created_at", { ascending: false }).limit(50);
        if (error) throw error;
        if (rows?.length) {
          const { data, error: claimError } = await admin.rpc("claim_notification_push_jobs",
            { p_actor: caller, p_notification_ids: rows.map(row => row.id), p_limit: 20 });
          if (claimError) throw claimError;
          jobs = (data || []) as Job[];
        }
      } else {
        // Retain the authorized staff API; UI now inserts notifications into
        // the inbox instead, so background dispatch does not double-send.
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
    }

    const finish = async (job: Job, retry: boolean, code: string) => {
      const { error } = await admin.rpc("finish_notification_push_job", { p_notification_id: job.notification_id,
        p_attempt: job.attempt, p_retry: retry, p_result_code: code });
      if (error) console.error("[push] job completion failed", { code: error.code ?? "unknown" });
    };

    const actorIds = [...new Set(jobs.map(job => job.sender_id).filter((id): id is string => !!id))];
    const actors = new Map<string,string>();
    if (actorIds.length) {
      const { data } = await admin.from("profiles").select("id,display_name,username").in("id", actorIds);
      for (const actor of data || []) actors.set(actor.id, actor.display_name || actor.username || "Someone");
    }
    const socialTypes = new Set(["like","comment","comment_reply","mention","friend_request","friend_accept",
      "follow","message","story_view","story_reaction","reaction","incoming_call"]);

    for (const job of jobs) {
      const name = job.sender_id ? actors.get(job.sender_id) || "Someone" : "Someone";
      const url = safeUrl(job.action_url);
      let ttl: number | undefined, expiresAt: number | undefined, tag = job.notification_id;
      // A queued alert must not disclose a newly-revoked Close Friends post.
      const postId = url.match(/^\/post\/([0-9a-fA-F-]{36})(?:$|[?#])/)?.[1];
      if (postId && uuid.test(postId)) {
        const { data: post, error: postError } = await admin.from("posts").select("user_id,visibility,is_archived").eq("id", postId).maybeSingle();
        if (postError) { await finish(job, true, "post_lookup_error"); continue; }
        if (!post || (post.is_archived && post.user_id !== job.recipient_id)) { await finish(job, false, "post_unavailable"); continue; }
        if (post.visibility === "close_friends" && post.user_id !== job.recipient_id) {
          const [membership, follows, blocks] = await Promise.all([
            admin.from("close_friends").select("owner_id").eq("owner_id", post.user_id).eq("friend_id", job.recipient_id).maybeSingle(),
            admin.from("friendships").select("id").eq("user_id", post.user_id).eq("friend_id", job.recipient_id).maybeSingle(),
            admin.from("blocked_users").select("id").or(`and(user_id.eq.${post.user_id},blocked_user_id.eq.${job.recipient_id}),and(user_id.eq.${job.recipient_id},blocked_user_id.eq.${post.user_id})`).limit(1),
          ]);
          if (membership.error || follows.error || blocks.error) { await finish(job, true, "audience_lookup_error"); continue; }
          if (!membership.data || !follows.data || blocks.data?.length) { await finish(job, false, "audience_revoked"); continue; }
        }
      }
      if (job.notification_type === "incoming_call") {
        // A persisted invite verifies both participants and ring expiry.
        const callId = new URL(url, "https://prangon.lovable.app").searchParams.get("call");
        if (!callId || !uuid.test(callId)) { await finish(job, false, "invalid_call"); continue; }
        const { data: invite, error } = await admin.from("call_invites").select("caller_id,receiver_id,status,expires_at")
          .eq("id", callId).maybeSingle();
        if (error) { await finish(job, true, "call_lookup_error"); continue; }
        if (!invite || invite.status !== "ringing" || invite.caller_id !== job.sender_id ||
          invite.receiver_id !== job.recipient_id || Date.parse(invite.expires_at) <= Date.now()) {
          await finish(job, false, "call_expired"); continue;
        }
        tag = `call-${callId}`;
        expiresAt = Date.parse(invite.expires_at);
        ttl = Math.max(0, Math.floor((expiresAt - Date.now()) / 1000));
        if (!ttl) { await finish(job, false, "call_expired"); continue; }
      }
      // Don't copy private chat contents or sensitive account details onto a
      // lock screen. The inbox retains the full original notification.
      const sensitive = /^(security|support|wallet|gift)/.test(job.notification_type);
      const message = sensitive ? "Open Prangon to read the details."
        : socialTypes.has(job.notification_type) && job.sender_id
          ? `${name} ${job.message.replace(/^Someone /, "")}` : job.message;
      deliveries.push({ userIds: [job.recipient_id], title: job.title.slice(0, 200), body: message.slice(0, 500),
        url, type: job.notification_type, tag, job, ttl, expiresAt });
    }

    let sent = 0, failed = 0, registered = 0, eligible = 0, disabledCount = 0;
    const stale: string[] = [];
    const failureCodes: Partial<Record<FailureCode, number>> = {};
    const sendDelivery = async (delivery: Delivery) => {
      const job = delivery.job;
      try {
        if (delivery.userIds !== "all" && delivery.userIds.length === 0) return;
        let query = admin.from("push_subscriptions").select("id,endpoint,p256dh,auth,user_id");
        if (delivery.userIds !== "all") query = query.in("user_id", delivery.userIds);
        if (delivery.deviceId) query = query.eq("id", delivery.deviceId);
        const { data: subs, error: subErr } = await query;
        if (subErr) throw subErr;
        if (!subs?.length) { if (job) await finish(job, false, "no_devices"); return; }
        registered += subs.length;
        const ids = [...new Set(subs.map(s => s.user_id))];
        const { data: settings, error: settingsErr } = await admin.from("user_settings")
          .select("user_id").in("user_id", ids).eq("notifications_enabled", false);
        if (settingsErr) throw settingsErr;
        const disabled = new Set((settings || []).map(s => s.user_id));
        const activeSubscriptions = subs.filter(s => !disabled.has(s.user_id));
        eligible += activeSubscriptions.length;
        disabledCount += subs.length - activeSubscriptions.length;
        if (!activeSubscriptions.length) { if (job) await finish(job, false, "disabled"); return; }
        if (delivery.expiresAt && delivery.expiresAt <= Date.now()) { if (job) await finish(job, false, "call_expired"); return; }
        const payload = JSON.stringify({ title: delivery.type === "message" ? "New message" : delivery.title, body: delivery.type === "message" ? "Open Prangon to read your new message." : delivery.body,
          url: delivery.url, type: delivery.type, tag: delivery.tag, expiresAt: delivery.expiresAt,
          ...(job && delivery.type === "message" ? { notificationId: job.notification_id } : {}) });
        let accepted = 0, transient = false;
        await Promise.all(activeSubscriptions.map(async sub => {
          try {
            // Device subscriptions originate in authenticated browser clients,
            // but endpoint is still user-supplied data. Never connect to an
            // arbitrary/private host on behalf of a forged subscription.
            if (getProvider(sub.endpoint) === "other") {
              failed++; failureCodes.invalid_subscription = (failureCodes.invalid_subscription || 0) + 1;
              console.error("[push] unsupported endpoint", { code: "invalid_subscription" });
              return;
            }
            await webpush.sendNotification({ endpoint: sub.endpoint, keys: { p256dh: sub.p256dh, auth: sub.auth } }, payload,
              { timeout: 10_000, TTL: delivery.expiresAt ? Math.max(0, Math.floor((delivery.expiresAt - Date.now()) / 1000)) : 3600,
                urgency: ["incoming_call", "message"].includes(delivery.type) ? "high" : "normal" });
            sent++; accepted++;
          } catch (err) {
            failed++;
            const status = (err as { statusCode?: number }).statusCode;
            const code = classifyFailure(err);
            failureCodes[code] = (failureCodes[code] ?? 0) + 1;
            if (code === "expired_subscription") stale.push(sub.id);
            if (code === "rate_limited" || code === "provider_unavailable" || code === "delivery_error") transient = true;
            console.error("[push] provider refusal", { provider: getProvider(sub.endpoint), status: status ?? null, code });
          }
        }));
        // Never replay a job after any device accepted it (would duplicate
        // notifications on that device). Retry only fully transient failures.
        if (job) await finish(job, !accepted && transient && !delivery.expiresAt, accepted ? "sent" : transient ? "transient_failure" : "provider_rejected");
      } catch (error) {
        if (job) await finish(job, true, "delivery_lookup_error");
        else throw error;
      }
    };
    // Bound provider concurrency and finish each job independently.
    for (let i = 0; i < deliveries.length; i += 5) await Promise.all(deliveries.slice(i, i + 5).map(sendDelivery));
    if (stale.length) await admin.from("push_subscriptions").delete().in("id", [...new Set(stale)]);
    return json({ sent, failed, registered, eligible, disabled: disabledCount, purged: stale.length, failureCodes, jobs: jobs.length });
  } catch (e) {
    console.error("[send-push-notification]", { code: (e as { code?: string })?.code ?? "unknown" });
    return json({ error: "Push delivery failed" }, 500);
  }
});
