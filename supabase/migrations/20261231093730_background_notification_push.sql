-- Durable server-driven notification delivery. Only trusted INSERTs into
-- notifications create jobs; no browser is required on the recipient side.
CREATE TABLE IF NOT EXISTS public.notification_push_jobs (
  notification_id uuid PRIMARY KEY REFERENCES public.notifications(id) ON DELETE CASCADE,
  state text NOT NULL DEFAULT 'pending' CHECK (state IN ('pending','processing','done')),
  attempts integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 3),
  queued_at timestamptz NOT NULL DEFAULT now(),
  next_attempt_at timestamptz NOT NULL DEFAULT now(),
  lease_until timestamptz,
  completed_at timestamptz,
  result_code text
);
ALTER TABLE public.notification_push_jobs ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.notification_push_jobs FROM PUBLIC, anon, authenticated;
-- pg_net temporarily stores HTTP headers before dispatch. Do not expose
-- another user's queued request or this dedicated token to browser roles.
REVOKE SELECT ON net.http_request_queue FROM PUBLIC, anon, authenticated;
CREATE INDEX IF NOT EXISTS notification_push_jobs_ready_idx
  ON public.notification_push_jobs (next_attempt_at, queued_at)
  WHERE state <> 'done';

-- Dedicated random credential remains inside Vault. It is never returned by
-- an RPC or stored in source. The request URL is this project's own Edge
-- function, not a caller-controlled URL.
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM vault.secrets WHERE name = 'prangon_push_dispatch_token') THEN
    PERFORM vault.create_secret(
      replace(gen_random_uuid()::text, '-', '') || replace(gen_random_uuid()::text, '-', ''),
      'prangon_push_dispatch_token',
      'Internal authentication for Prangon background notification dispatch'
    );
  END IF;
END;
$$;

CREATE OR REPLACE FUNCTION public.request_notification_push_drain()
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE secret_token text;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM public.notification_push_jobs AS j
    WHERE j.state = 'pending' AND j.next_attempt_at <= now()
       OR j.state = 'processing' AND j.lease_until < now()) THEN RETURN; END IF;
  SELECT decrypted_secret INTO secret_token FROM vault.decrypted_secrets
  WHERE name = 'prangon_push_dispatch_token' LIMIT 1;
  IF secret_token IS NULL THEN RETURN; END IF;
  -- pg_net submits only after the surrounding transaction commits.
  PERFORM net.http_post(
    url := 'https://tlknidtjixekowxmhacw.supabase.co/functions/v1/send-push-notification',
    headers := jsonb_build_object('Content-Type', 'application/json', 'X-Prangon-Dispatch', secret_token),
    body := jsonb_build_object('background', true),
    timeout_milliseconds := 60000
  );
EXCEPTION WHEN OTHERS THEN
  -- Do not block a legitimate message/comment/etc if the push service is
  -- temporarily unavailable; the durable jobs remain eligible for later drain.
  RAISE WARNING 'Prangon push drain could not be queued (SQLSTATE %)', SQLSTATE;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.request_notification_push_drain() FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.enqueue_notification_push_jobs()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
BEGIN
  INSERT INTO public.notification_push_jobs (notification_id)
    SELECT n.id FROM inserted_notifications AS n
    WHERE COALESCE(n.is_read, false) = false
      AND EXISTS (SELECT 1 FROM public.push_subscriptions AS s WHERE s.user_id = n.user_id)
      AND NOT EXISTS (SELECT 1 FROM public.user_settings AS us
        WHERE us.user_id = n.user_id AND us.notifications_enabled = false)
    ON CONFLICT DO NOTHING;
  IF FOUND THEN PERFORM public.request_notification_push_drain(); END IF;
  RETURN NULL;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.enqueue_notification_push_jobs() FROM PUBLIC, anon, authenticated, service_role;
DROP TRIGGER IF EXISTS enqueue_notification_push_after_insert ON public.notifications;
CREATE TRIGGER enqueue_notification_push_after_insert
AFTER INSERT ON public.notifications
REFERENCING NEW TABLE AS inserted_notifications
FOR EACH STATEMENT EXECUTE FUNCTION public.enqueue_notification_push_jobs();

-- Edge service-role only. A background caller must prove possession of the
-- Vault secret; a client fallback must pass the verified JWT user ID and a
-- bounded array of their freshly created notifications. Both share the same
-- row lock and lease, avoiding duplicate delivery.
CREATE OR REPLACE FUNCTION public.claim_notification_push_jobs(
  p_dispatch_token text DEFAULT NULL,
  p_actor uuid DEFAULT NULL,
  p_notification_ids uuid[] DEFAULT NULL,
  p_limit integer DEFAULT 20
) RETURNS TABLE (
  notification_id uuid, attempt integer, recipient_id uuid, sender_id uuid,
  notification_type text, title text, message text, action_url text
) LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE
  secret_token text;
  is_background boolean := p_dispatch_token IS NOT NULL;
  job record;
  claimed_id uuid;
  claimed_attempt integer;
BEGIN
  IF is_background THEN
    SELECT decrypted_secret INTO secret_token FROM vault.decrypted_secrets
    WHERE name = 'prangon_push_dispatch_token' LIMIT 1;
    IF secret_token IS NULL OR secret_token IS DISTINCT FROM p_dispatch_token THEN
      RAISE EXCEPTION 'Invalid dispatch credential' USING ERRCODE = '42501';
    END IF;
  ELSIF p_actor IS NULL OR p_notification_ids IS NULL OR cardinality(p_notification_ids) > 50 THEN
    RAISE EXCEPTION 'Invalid dispatch scope' USING ERRCODE = '42501';
  END IF;

  -- Do not replay old inbox history or repeatedly attempt unavailable jobs.
  UPDATE public.notification_push_jobs AS j
  SET state = 'done', completed_at = now(), lease_until = NULL,
      result_code = 'expired'
  WHERE j.state <> 'done' AND (j.queued_at < now() - interval '24 hours'
    OR (j.attempts >= 3 AND COALESCE(j.lease_until, now()) <= now()));

  FOR job IN
    SELECT j.notification_id AS nid, j.attempts, n.user_id, n.from_user_id,
      n.type, n.title, n.message, n.action_url
    FROM public.notification_push_jobs AS j
    JOIN public.notifications AS n ON n.id = j.notification_id
    WHERE j.state <> 'done' AND j.attempts < 3
      AND (j.state = 'pending' AND j.next_attempt_at <= now()
        OR j.state = 'processing' AND j.lease_until < now())
      AND (is_background OR (
        n.from_user_id = p_actor AND n.id = ANY(p_notification_ids)
        AND n.created_at >= now() - interval '2 minutes'))
    ORDER BY CASE WHEN n.type = 'incoming_call' THEN 0 ELSE 1 END, j.queued_at
    LIMIT LEAST(GREATEST(COALESCE(p_limit, 20), 1), 50)
    FOR UPDATE OF j SKIP LOCKED
  LOOP
    -- Existing legacy edge deployments may have claimed a notification before
    -- the new worker was deployed. Respect that claim on the first attempt.
    IF job.attempts = 0 THEN
      claimed_id := NULL;
      INSERT INTO public.notification_push_claims (notification_id)
      VALUES (job.nid) ON CONFLICT DO NOTHING RETURNING notification_push_claims.notification_id INTO claimed_id;
      IF claimed_id IS NULL THEN
        UPDATE public.notification_push_jobs AS j SET state = 'done', completed_at = now(),
          result_code = 'legacy_claim' WHERE j.notification_id = job.nid;
        CONTINUE;
      END IF;
    END IF;

    UPDATE public.notification_push_jobs AS j
    SET state = 'processing', attempts = j.attempts + 1, lease_until = now() + interval '2 minutes'
    WHERE j.notification_id = job.nid RETURNING j.attempts INTO claimed_attempt;

    notification_id := job.nid;
    attempt := claimed_attempt;
    recipient_id := job.user_id;
    sender_id := job.from_user_id;
    notification_type := job.type;
    title := job.title;
    message := job.message;
    action_url := job.action_url;
    RETURN NEXT;
  END LOOP;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.claim_notification_push_jobs(text, uuid, uuid[], integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.claim_notification_push_jobs(text, uuid, uuid[], integer) TO service_role;

CREATE OR REPLACE FUNCTION public.finish_notification_push_job(
  p_notification_id uuid, p_attempt integer, p_retry boolean, p_result_code text
) RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
BEGIN
  UPDATE public.notification_push_jobs AS j
  SET state = CASE WHEN p_retry AND j.attempts < 3 THEN 'pending' ELSE 'done' END,
      next_attempt_at = now() + make_interval(secs => 30 * j.attempts),
      lease_until = NULL,
      completed_at = CASE WHEN p_retry AND j.attempts < 3 THEN NULL ELSE now() END,
      result_code = left(COALESCE(p_result_code, 'unknown'), 80)
  WHERE j.notification_id = p_notification_id AND j.state = 'processing' AND j.attempts = p_attempt;
  RETURN FOUND;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.finish_notification_push_job(uuid, integer, boolean, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.finish_notification_push_job(uuid, integer, boolean, text) TO service_role;
