-- Private draft: native FCM uses a separate outbox and transport from web push.
-- Apply only after Firebase Android registration and server credentials verified.
CREATE TABLE IF NOT EXISTS public.native_push_devices (
  installation_id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  token text NOT NULL UNIQUE CHECK (length(token) BETWEEN 20 AND 4096 AND token ~ '^[A-Za-z0-9_:.-]+$'),
  updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
ALTER TABLE public.native_push_devices ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_push_devices FROM PUBLIC, anon, authenticated;
GRANT SELECT, DELETE ON public.native_push_devices TO service_role;
CREATE INDEX IF NOT EXISTS native_push_devices_user_idx ON public.native_push_devices(user_id,updated_at);

-- Installation UUID is independently generated on the device. No token or
-- installation identifiers are readable through public PostgREST tables.
CREATE OR REPLACE FUNCTION public.register_native_push_device(p_installation_id uuid,p_token text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE u uuid:=auth.uid(); existing uuid;
BEGIN
  IF u IS NULL OR COALESCE(auth.jwt()->>'is_anonymous','false')='true' OR p_installation_id IS NULL OR p_token IS NULL OR length(p_token) NOT BETWEEN 20 AND 4096 OR p_token !~ '^[A-Za-z0-9_:.-]+$' THEN
    RAISE EXCEPTION 'Invalid device registration' USING ERRCODE='42501';
  END IF;
  IF EXISTS(SELECT 1 FROM public.user_settings WHERE user_id=u AND notifications_enabled=false) THEN
    RAISE EXCEPTION 'Account notifications are disabled' USING ERRCODE='42501';
  END IF;
  -- A conflicting token must not let a different installation steal another
  -- account's device entry. A legitimate reinstall receives a new FCM token.
  SELECT installation_id INTO existing FROM public.native_push_devices WHERE token=p_token;
  IF existing IS NOT NULL AND existing<>p_installation_id THEN
    RAISE EXCEPTION 'Device token conflict' USING ERRCODE='23505';
  END IF;
  INSERT INTO public.native_push_devices(installation_id,user_id,token,updated_at)
    VALUES(p_installation_id,u,p_token,clock_timestamp())
    ON CONFLICT(installation_id) DO UPDATE SET user_id=EXCLUDED.user_id,token=EXCLUDED.token,updated_at=EXCLUDED.updated_at
      WHERE public.native_push_devices.user_id=u OR public.native_push_devices.token=p_token;
  IF NOT FOUND THEN RAISE EXCEPTION 'Invalid device ownership' USING ERRCODE='42501'; END IF;
  RETURN true;
END;
$$;
CREATE OR REPLACE FUNCTION public.unregister_native_push_device(p_installation_id uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
  IF auth.uid() IS NULL OR COALESCE(auth.jwt()->>'is_anonymous','false')='true' THEN RAISE EXCEPTION 'Unauthorized' USING ERRCODE='42501'; END IF;
  DELETE FROM public.native_push_devices WHERE installation_id=p_installation_id AND user_id=auth.uid();
  RETURN true; -- idempotent and does not disclose another owner's registration
END;
$$;
REVOKE ALL ON FUNCTION public.register_native_push_device(uuid,text) FROM PUBLIC, anon, service_role;
REVOKE ALL ON FUNCTION public.unregister_native_push_device(uuid) FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION public.register_native_push_device(uuid,text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.unregister_native_push_device(uuid) TO authenticated;

CREATE TABLE IF NOT EXISTS public.native_notification_push_jobs (
  notification_id uuid PRIMARY KEY REFERENCES public.notifications(id) ON DELETE CASCADE,
  state text NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','processing','done')),
  attempts integer NOT NULL DEFAULT 0 CHECK(attempts BETWEEN 0 AND 3),
  queued_at timestamptz NOT NULL DEFAULT now(),next_attempt_at timestamptz NOT NULL DEFAULT now(),
  lease_until timestamptz,completed_at timestamptz,result_code text
);
ALTER TABLE public.native_notification_push_jobs ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_notification_push_jobs FROM PUBLIC,anon,authenticated,service_role;
CREATE INDEX IF NOT EXISTS native_notification_push_ready ON public.native_notification_push_jobs(next_attempt_at,queued_at) WHERE state<>'done';

CREATE TABLE IF NOT EXISTS public.native_push_dispatch_nonces (
  nonce text PRIMARY KEY CHECK(nonce ~ '^[a-f0-9]{32}$'), consumed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
ALTER TABLE public.native_push_dispatch_nonces ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_push_dispatch_nonces FROM PUBLIC,anon,authenticated,service_role;

-- Reuse only the server-only Vault secret, with a separate HMAC domain and
-- separate nonce store. Never emit plaintext credentials to pg_net.
CREATE OR REPLACE FUNCTION public.request_native_push_drain()
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE secret_token text; stamp text; nonce_value text; signature text;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM public.native_notification_push_jobs j WHERE
      (j.state='pending' AND j.next_attempt_at<=now()) OR (j.state='processing' AND j.lease_until<now())) THEN RETURN; END IF;
  SELECT decrypted_secret INTO secret_token FROM vault.decrypted_secrets WHERE name='prangon_push_dispatch_token' LIMIT 1;
  IF secret_token IS NULL THEN RETURN; END IF;
  stamp:=floor(extract(epoch FROM clock_timestamp()))::bigint::text;
  nonce_value:=replace(gen_random_uuid()::text,'-','');
  signature:=encode(extensions.hmac('prangon.native.push.v1:'||stamp||':'||nonce_value,secret_token,'sha256'),'hex');
  PERFORM net.http_post(url:='https://tlknidtjixekowxmhacw.supabase.co/functions/v1/send-native-push',
    headers:=jsonb_build_object('Content-Type','application/json','X-Prangon-Native-Dispatch','v1.'||stamp||'.'||nonce_value||'.'||signature),
    body:=jsonb_build_object('background',true),timeout_milliseconds:=60000);
EXCEPTION WHEN OTHERS THEN
  RAISE WARNING 'Native push drain could not be queued (SQLSTATE %)',SQLSTATE;
END;
$$;
REVOKE ALL ON FUNCTION public.request_native_push_drain() FROM PUBLIC,anon,authenticated,service_role;

CREATE OR REPLACE FUNCTION public.enqueue_native_notification_push()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
  INSERT INTO public.native_notification_push_jobs(notification_id)
    SELECT n.id FROM inserted_native_notifications n
    WHERE COALESCE(n.is_read,false)=false
      AND EXISTS(SELECT 1 FROM public.native_push_devices d WHERE d.user_id=n.user_id AND d.updated_at>=now()-interval '45 days')
      AND NOT EXISTS(SELECT 1 FROM public.user_settings s WHERE s.user_id=n.user_id AND s.notifications_enabled=false)
    ON CONFLICT DO NOTHING;
  IF FOUND THEN PERFORM public.request_native_push_drain(); END IF;
  RETURN NULL;
END;
$$;
REVOKE ALL ON FUNCTION public.enqueue_native_notification_push() FROM PUBLIC,anon,authenticated,service_role;
DROP TRIGGER IF EXISTS enqueue_native_notification_push_after_insert ON public.notifications;
CREATE TRIGGER enqueue_native_notification_push_after_insert AFTER INSERT ON public.notifications
REFERENCING NEW TABLE AS inserted_native_notifications FOR EACH STATEMENT EXECUTE FUNCTION public.enqueue_native_notification_push();

CREATE OR REPLACE FUNCTION public.claim_native_push_jobs(p_dispatch_proof text,p_limit int DEFAULT 20)
RETURNS TABLE(notification_id uuid,attempt int,recipient_id uuid,sender_id uuid,notification_type text,action_url text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE secret_token text; stamp text; nonce_value text; signature text; expected text; consumed text; stamp_now bigint; job record;
BEGIN
  IF p_dispatch_proof IS NULL OR p_dispatch_proof !~ '^v1\.[0-9]{10}\.[a-f0-9]{32}\.[a-f0-9]{64}$' THEN
    RAISE EXCEPTION 'Invalid dispatch proof' USING ERRCODE='42501';
  END IF;
  stamp:=split_part(p_dispatch_proof,'.',2);nonce_value:=split_part(p_dispatch_proof,'.',3);signature:=split_part(p_dispatch_proof,'.',4);
  stamp_now:=floor(extract(epoch FROM clock_timestamp()))::bigint;
  IF stamp::bigint>stamp_now+5 OR stamp::bigint<stamp_now-120 THEN RAISE EXCEPTION 'Expired dispatch proof' USING ERRCODE='42501'; END IF;
  SELECT decrypted_secret INTO secret_token FROM vault.decrypted_secrets WHERE name='prangon_push_dispatch_token' LIMIT 1;
  expected:=encode(extensions.hmac('prangon.native.push.v1:'||stamp||':'||nonce_value,secret_token,'sha256'),'hex');
  IF secret_token IS NULL OR expected IS DISTINCT FROM signature THEN RAISE EXCEPTION 'Invalid dispatch proof' USING ERRCODE='42501'; END IF;
  DELETE FROM public.native_push_dispatch_nonces WHERE consumed_at<clock_timestamp()-interval '5 minutes';
  INSERT INTO public.native_push_dispatch_nonces(nonce) VALUES(nonce_value) ON CONFLICT DO NOTHING RETURNING nonce INTO consumed;
  IF consumed IS NULL THEN RAISE EXCEPTION 'Dispatch proof already consumed' USING ERRCODE='42501'; END IF;
  UPDATE public.native_notification_push_jobs j SET state='done',completed_at=now(),lease_until=NULL,result_code='expired'
    WHERE j.state<>'done' AND (j.queued_at<now()-interval '24 hours' OR (j.attempts>=3 AND COALESCE(j.lease_until,now())<=now()));
  FOR job IN SELECT j.notification_id AS nid,j.attempts,n.user_id,n.from_user_id,n.type,n.action_url
    FROM public.native_notification_push_jobs j JOIN public.notifications n ON n.id=j.notification_id
    WHERE j.state<>'done' AND j.attempts<3 AND
      ((j.state='pending' AND j.next_attempt_at<=now()) OR (j.state='processing' AND j.lease_until<now()))
    ORDER BY CASE WHEN n.type='incoming_call' THEN 0 ELSE 1 END,j.queued_at LIMIT LEAST(GREATEST(COALESCE(p_limit,20),1),50) FOR UPDATE OF j SKIP LOCKED
  LOOP
    UPDATE public.native_notification_push_jobs j SET state='processing',attempts=j.attempts+1,lease_until=now()+interval '2 minutes'
    WHERE j.notification_id=job.nid RETURNING j.attempts INTO attempt;
    notification_id:=job.nid;recipient_id:=job.user_id;sender_id:=job.from_user_id;notification_type:=job.type;action_url:=job.action_url;RETURN NEXT;
  END LOOP;
END;
$$;
REVOKE ALL ON FUNCTION public.claim_native_push_jobs(text,int) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.claim_native_push_jobs(text,int) TO service_role;

CREATE OR REPLACE FUNCTION public.finish_native_push_job(p_notification_id uuid,p_attempt int,p_retry boolean,p_code text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
  UPDATE public.native_notification_push_jobs j SET state=CASE WHEN p_retry AND j.attempts<3 THEN 'pending' ELSE 'done' END,
    next_attempt_at=now()+make_interval(secs=>30*j.attempts),lease_until=NULL,
    completed_at=CASE WHEN p_retry AND j.attempts<3 THEN NULL ELSE now() END,result_code=left(COALESCE(p_code,'unknown'),80)
    WHERE j.notification_id=p_notification_id AND j.attempts=p_attempt AND j.state='processing';
  RETURN FOUND;
END;
$$;
REVOKE ALL ON FUNCTION public.finish_native_push_job(uuid,int,boolean,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.finish_native_push_job(uuid,int,boolean,text) TO service_role;

-- The web notification stack already installed pg_cron. This adds a separate
-- retry drain, not changes to the existing VAPID/web schedule.
DO $$
BEGIN
 IF to_regnamespace('cron') IS NOT NULL AND NOT EXISTS(SELECT 1 FROM cron.job WHERE jobname='prangon-native-push-drain') THEN
   PERFORM cron.schedule('prangon-native-push-drain','* * * * *','SELECT public.request_native_push_drain();');
 END IF;
END;$$;
NOTIFY pgrst,'reload schema';
