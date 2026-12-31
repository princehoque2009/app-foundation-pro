-- pg_net's request queue can be readable to database roles on hosted Supabase.
-- Never place a long-lived Vault secret into that queue. Rotate the previous
-- credential, then enqueue only short-lived, single-use HMAC proofs.
DO $$
DECLARE secret_id uuid;
BEGIN
  SELECT id INTO secret_id FROM vault.secrets WHERE name = 'prangon_push_dispatch_token' LIMIT 1;
  IF secret_id IS NULL THEN RAISE EXCEPTION 'Missing background push credential'; END IF;
  PERFORM vault.update_secret(secret_id,
    replace(gen_random_uuid()::text, '-', '') || replace(gen_random_uuid()::text, '-', ''),
    NULL, NULL, NULL);
END;
$$;

CREATE TABLE IF NOT EXISTS public.notification_push_dispatch_nonces (
  nonce text PRIMARY KEY CHECK (nonce ~ '^[a-f0-9]{32}$'),
  consumed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
ALTER TABLE public.notification_push_dispatch_nonces ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.notification_push_dispatch_nonces FROM PUBLIC, anon, authenticated, service_role;

-- Keep the already-validated leasing/dedup implementation private. Its
-- persistent credential comparison is now invoked only inside this DB.
DO $$
BEGIN
  IF to_regprocedure('public.claim_notification_push_jobs_internal(text,uuid,uuid[],integer)') IS NULL THEN
    ALTER FUNCTION public.claim_notification_push_jobs(text,uuid,uuid[],integer)
      RENAME TO claim_notification_push_jobs_internal;
  END IF;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.claim_notification_push_jobs_internal(text,uuid,uuid[],integer)
  FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.request_notification_push_drain()
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE
  secret_token text;
  stamp text;
  nonce text;
  signature text;
  proof text;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM public.notification_push_jobs AS j
    WHERE j.state = 'pending' AND j.next_attempt_at <= now()
       OR j.state = 'processing' AND j.lease_until < now()) THEN RETURN; END IF;
  SELECT decrypted_secret INTO secret_token FROM vault.decrypted_secrets
    WHERE name = 'prangon_push_dispatch_token' LIMIT 1;
  IF secret_token IS NULL THEN RETURN; END IF;

  stamp := floor(extract(epoch FROM clock_timestamp()))::bigint::text;
  nonce := replace(gen_random_uuid()::text, '-', '');
  signature := encode(extensions.hmac('prangon.push.v1:' || stamp || ':' || nonce, secret_token, 'sha256'), 'hex');
  proof := 'v1.' || stamp || '.' || nonce || '.' || signature;
  PERFORM net.http_post(
    url := 'https://tlknidtjixekowxmhacw.supabase.co/functions/v1/send-push-notification',
    headers := jsonb_build_object('Content-Type', 'application/json', 'X-Prangon-Dispatch', proof),
    body := jsonb_build_object('background', true),
    timeout_milliseconds := 60000
  );
EXCEPTION WHEN OTHERS THEN
  RAISE WARNING 'Prangon push drain could not be queued (SQLSTATE %)', SQLSTATE;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.request_notification_push_drain() FROM PUBLIC, anon, authenticated, service_role;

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
  stamp text;
  nonce_value text;
  signature text;
  expected_signature text;
  epoch_now bigint := floor(extract(epoch FROM clock_timestamp()))::bigint;
  epoch_stamp bigint;
  consumed_nonce text;
BEGIN
  IF p_dispatch_token IS NULL THEN
    -- Authenticated client fallbacks have already been verified by the Edge
    -- handler; the internal function still enforces actor scope and leases.
    RETURN QUERY SELECT * FROM public.claim_notification_push_jobs_internal(NULL, p_actor, p_notification_ids, p_limit);
    RETURN;
  END IF;

  IF p_dispatch_token !~ '^v1\.[0-9]{10}\.[a-f0-9]{32}\.[a-f0-9]{64}$' THEN
    RAISE EXCEPTION 'Invalid dispatch proof' USING ERRCODE = '42501';
  END IF;
  stamp := split_part(p_dispatch_token, '.', 2);
  nonce_value := split_part(p_dispatch_token, '.', 3);
  signature := split_part(p_dispatch_token, '.', 4);
  epoch_stamp := stamp::bigint;
  IF epoch_stamp > epoch_now + 5 OR epoch_stamp < epoch_now - 120 THEN
    RAISE EXCEPTION 'Expired dispatch proof' USING ERRCODE = '42501';
  END IF;

  SELECT decrypted_secret INTO secret_token FROM vault.decrypted_secrets
    WHERE name = 'prangon_push_dispatch_token' LIMIT 1;
  IF secret_token IS NULL THEN RAISE EXCEPTION 'Invalid dispatch proof' USING ERRCODE = '42501'; END IF;
  expected_signature := encode(extensions.hmac('prangon.push.v1:' || stamp || ':' || nonce_value, secret_token, 'sha256'), 'hex');
  IF signature IS DISTINCT FROM expected_signature THEN
    RAISE EXCEPTION 'Invalid dispatch proof' USING ERRCODE = '42501';
  END IF;

  -- Keep consumed proofs longer than their maximum validity. The unique
  -- nonce constraint prevents concurrent replay, including same-second use.
  DELETE FROM public.notification_push_dispatch_nonces
    WHERE consumed_at < clock_timestamp() - interval '5 minutes';
  INSERT INTO public.notification_push_dispatch_nonces AS consumed (nonce)
    VALUES (nonce_value) ON CONFLICT DO NOTHING RETURNING consumed.nonce INTO consumed_nonce;
  IF consumed_nonce IS NULL THEN
    RAISE EXCEPTION 'Dispatch proof already consumed' USING ERRCODE = '42501';
  END IF;

  -- The durable queue implementation receives the secret only as a private
  -- intra-database argument; neither the queue, Edge nor response sees it.
  RETURN QUERY SELECT * FROM public.claim_notification_push_jobs_internal(secret_token, NULL, NULL, p_limit);
END;
$$;
REVOKE EXECUTE ON FUNCTION public.claim_notification_push_jobs(text,uuid,uuid[],integer)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.claim_notification_push_jobs(text,uuid,uuid[],integer) TO service_role;

NOTIFY pgrst, 'reload schema';
