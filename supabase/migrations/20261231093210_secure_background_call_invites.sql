-- Private, durable call state lets a recipient open a background push and
-- answer only while the caller's invitation is still active.
CREATE TABLE IF NOT EXISTS public.call_invites (
  id uuid PRIMARY KEY,
  caller_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  receiver_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  conversation_id uuid NOT NULL REFERENCES public.conversations(id) ON DELETE CASCADE,
  call_type text NOT NULL CHECK (call_type IN ('audio','video')),
  status text NOT NULL DEFAULT 'ringing' CHECK (status IN ('ringing','accepted','rejected','ended','busy','expired')),
  offer jsonb,
  answer jsonb,
  duration integer CHECK (duration IS NULL OR duration BETWEEN 0 AND 21600),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL DEFAULT (now() + interval '60 seconds'),
  CHECK (caller_id <> receiver_id)
);
CREATE INDEX IF NOT EXISTS idx_call_invites_receiver ON public.call_invites(receiver_id,status,expires_at);
CREATE INDEX IF NOT EXISTS idx_call_invites_caller ON public.call_invites(caller_id,status,expires_at);

CREATE TABLE IF NOT EXISTS public.call_invite_ice (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  call_id uuid NOT NULL REFERENCES public.call_invites(id) ON DELETE CASCADE,
  sender_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  candidate jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_call_invite_ice_call ON public.call_invite_ice(call_id,created_at);
ALTER TABLE public.call_invites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.call_invite_ice ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.call_invites,public.call_invite_ice FROM PUBLIC,anon,authenticated;
GRANT SELECT ON public.call_invites,public.call_invite_ice TO authenticated;
GRANT ALL ON public.call_invites,public.call_invite_ice TO service_role;

DROP POLICY IF EXISTS "Call participants view their invitations" ON public.call_invites;
CREATE POLICY "Call participants view their invitations"
  ON public.call_invites FOR SELECT TO authenticated
  USING (
    (SELECT auth.uid()) IN (caller_id,receiver_id)
    AND NOT COALESCE(((SELECT auth.jwt())->>'is_anonymous')::boolean,false)
    AND (expires_at > now() OR status NOT IN ('ringing','accepted'))
  );
DROP POLICY IF EXISTS "Call participants view active ICE" ON public.call_invite_ice;
CREATE POLICY "Call participants view active ICE"
  ON public.call_invite_ice FOR SELECT TO authenticated
  USING (
    EXISTS (SELECT 1 FROM public.call_invites i
      WHERE i.id = call_invite_ice.call_id
      AND (SELECT auth.uid()) IN (i.caller_id,i.receiver_id)
      AND i.status IN ('ringing','accepted') AND i.expires_at > now())
  );

-- All non-service writes go through these narrow RPCs, never through
-- caller-supplied actor IDs or a broadcast channel.
CREATE OR REPLACE FUNCTION public.create_call_invite(
  p_id uuid, p_receiver_id uuid, p_call_type text, p_offer jsonb, p_conversation_id uuid DEFAULT NULL
) RETURNS public.call_invites
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_actor uuid := auth.uid();
  v_conv uuid;
  v_invite public.call_invites;
  v_expired uuid[];
BEGIN
  IF v_actor IS NULL OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
     OR p_receiver_id IS NULL OR p_receiver_id=v_actor OR p_id IS NULL
     OR NOT EXISTS (SELECT 1 FROM auth.users WHERE id=p_receiver_id)
     OR NOT EXISTS (SELECT 1 FROM public.friendships WHERE user_id=v_actor AND friend_id=p_receiver_id)
     OR EXISTS (SELECT 1 FROM public.blocked_users WHERE
       (user_id=v_actor AND blocked_user_id=p_receiver_id) OR (user_id=p_receiver_id AND blocked_user_id=v_actor))
  THEN RAISE EXCEPTION 'Not authorized to call this user' USING ERRCODE='42501'; END IF;
  IF p_call_type IS NULL OR p_call_type NOT IN ('audio','video')
     OR p_offer IS NULL OR jsonb_typeof(p_offer) IS DISTINCT FROM 'object' OR p_offer->>'type' IS DISTINCT FROM 'offer'
     OR jsonb_typeof(p_offer->'sdp') IS DISTINCT FROM 'string' OR p_offer->>'sdp' NOT LIKE 'v=0%'
     OR COALESCE(length(p_offer->>'sdp'),0) NOT BETWEEN 1 AND 65536
     OR octet_length(p_offer::text)>70000
  THEN RAISE EXCEPTION 'Invalid call offer' USING ERRCODE='22023'; END IF;

  -- Lock both accounts in deterministic order; only one active call
  -- per account and duplicate retries cannot generate duplicate alerts.
  PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(LEAST(v_actor::text,p_receiver_id::text),0));
  PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(GREATEST(v_actor::text,p_receiver_id::text),0));

  WITH expired AS (
    UPDATE public.call_invites SET status='expired',offer=NULL,answer=NULL,updated_at=now()
    WHERE status IN ('ringing','accepted') AND expires_at<=now()
      AND (caller_id IN (v_actor,p_receiver_id) OR receiver_id IN (v_actor,p_receiver_id))
    RETURNING id
  ) SELECT array_agg(id) INTO v_expired FROM expired;
  IF v_expired IS NOT NULL THEN DELETE FROM public.call_invite_ice WHERE call_id=ANY(v_expired); END IF;
  SELECT * INTO v_invite FROM public.call_invites WHERE id=p_id;
  IF FOUND THEN
    IF v_invite.caller_id=v_actor AND v_invite.receiver_id=p_receiver_id
      AND v_invite.call_type=p_call_type AND v_invite.status='ringing'
      AND v_invite.expires_at>now() AND v_invite.offer=p_offer THEN RETURN v_invite; END IF;
    RAISE EXCEPTION 'Call invitation is no longer available' USING ERRCODE='22023';
  END IF;

  IF EXISTS (SELECT 1 FROM public.call_invites i WHERE i.status IN ('ringing','accepted')
    AND i.expires_at>now() AND (i.caller_id IN (v_actor,p_receiver_id) OR i.receiver_id IN (v_actor,p_receiver_id)))
  THEN RAISE EXCEPTION 'A call is already in progress. Try again later.' USING ERRCODE='P0001'; END IF;
  IF (SELECT count(*) FROM public.call_invites WHERE caller_id=v_actor AND created_at>now()-interval '2 minutes')>=8
  THEN RAISE EXCEPTION 'Too many calls. Try again later.' USING ERRCODE='P0001'; END IF;

  -- Never treat a shared group chat as a direct call conversation.
  SELECT cp.conversation_id INTO v_conv
  FROM public.conversation_participants cp
  WHERE cp.conversation_id=p_conversation_id
  GROUP BY cp.conversation_id
  HAVING count(DISTINCT cp.user_id)=2 AND bool_or(cp.user_id=v_actor) AND bool_or(cp.user_id=p_receiver_id);
  IF v_conv IS NULL THEN
    SELECT cp.conversation_id INTO v_conv
    FROM public.conversation_participants cp
    WHERE cp.conversation_id IN (
      SELECT conversation_id FROM public.conversation_participants WHERE user_id=v_actor
      INTERSECT SELECT conversation_id FROM public.conversation_participants WHERE user_id=p_receiver_id
    )
    GROUP BY cp.conversation_id HAVING count(DISTINCT cp.user_id)=2 LIMIT 1;
  END IF;
  IF v_conv IS NULL THEN
    INSERT INTO public.conversations DEFAULT VALUES RETURNING id INTO v_conv;
    INSERT INTO public.conversation_participants(conversation_id,user_id) VALUES(v_conv,v_actor),(v_conv,p_receiver_id);
  END IF;
  INSERT INTO public.call_invites(id,caller_id,receiver_id,conversation_id,call_type,offer)
  VALUES(p_id,v_actor,p_receiver_id,v_conv,p_call_type,p_offer) RETURNING * INTO v_invite;
  RETURN v_invite;
END $$;

CREATE OR REPLACE FUNCTION public.transition_call_invite(
  p_id uuid, p_status text, p_answer jsonb DEFAULT NULL, p_duration integer DEFAULT NULL
) RETURNS public.call_invites
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid := auth.uid(); v_invite public.call_invites;
BEGIN
  SELECT * INTO v_invite FROM public.call_invites WHERE id=p_id FOR UPDATE;
  IF NOT FOUND OR v_actor IS NULL OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
     OR v_actor NOT IN (v_invite.caller_id,v_invite.receiver_id)
  THEN RAISE EXCEPTION 'Call invitation unavailable' USING ERRCODE='42501'; END IF;
  IF v_invite.status IN ('ringing','accepted') AND v_invite.expires_at<=now() THEN
    UPDATE public.call_invites SET status='expired',offer=NULL,answer=NULL,updated_at=now() WHERE id=p_id RETURNING * INTO v_invite;
    DELETE FROM public.call_invite_ice WHERE call_id=p_id;
    RETURN v_invite;
  END IF;
  IF p_status IS NULL OR p_status NOT IN ('accepted','rejected','busy','ended')
    OR (p_status IN ('accepted','rejected','busy') AND v_actor<>v_invite.receiver_id)
  THEN RAISE EXCEPTION 'Call status cannot be changed' USING ERRCODE='42501'; END IF;
  IF v_invite.status=p_status AND (p_status<>'accepted' OR v_invite.answer=p_answer) THEN RETURN v_invite; END IF;
  IF p_status='accepted' THEN
    IF v_actor<>v_invite.receiver_id OR v_invite.status<>'ringing'
      OR EXISTS (SELECT 1 FROM public.blocked_users WHERE
        (user_id=v_invite.caller_id AND blocked_user_id=v_invite.receiver_id) OR
        (user_id=v_invite.receiver_id AND blocked_user_id=v_invite.caller_id))
      OR p_answer IS NULL OR jsonb_typeof(p_answer) IS DISTINCT FROM 'object'
      OR p_answer->>'type' IS DISTINCT FROM 'answer'
      OR jsonb_typeof(p_answer->'sdp') IS DISTINCT FROM 'string' OR p_answer->>'sdp' NOT LIKE 'v=0%'
      OR COALESCE(length(p_answer->>'sdp'),0) NOT BETWEEN 1 AND 65536 OR octet_length(p_answer::text)>70000
    THEN RAISE EXCEPTION 'Call cannot be accepted' USING ERRCODE='42501'; END IF;
    UPDATE public.call_invites SET status='accepted',answer=p_answer,updated_at=now(),expires_at=now()+interval '6 hours'
      WHERE id=p_id RETURNING * INTO v_invite;
    RETURN v_invite;
  END IF;
  IF (p_status IN ('rejected','busy') AND v_actor=v_invite.receiver_id AND v_invite.status='ringing')
    OR (p_status='ended' AND (v_invite.status='accepted' OR (v_invite.status='ringing' AND v_actor=v_invite.caller_id)))
  THEN
    UPDATE public.call_invites SET status=p_status,offer=NULL,answer=NULL,updated_at=now(),expires_at=now(),
      duration=CASE WHEN v_invite.status='accepted' THEN LEAST(GREATEST(COALESCE(p_duration,0),0),21600) ELSE NULL END
    WHERE id=p_id RETURNING * INTO v_invite;
    DELETE FROM public.call_invite_ice WHERE call_id=p_id;
    RETURN v_invite;
  END IF;
  RAISE EXCEPTION 'Call status cannot be changed' USING ERRCODE='42501';
END $$;

CREATE OR REPLACE FUNCTION public.add_call_invite_ice(p_call_id uuid,p_candidate jsonb)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid:=auth.uid(); v_invite public.call_invites; v_id uuid;
BEGIN
  SELECT * INTO v_invite FROM public.call_invites WHERE id=p_call_id FOR UPDATE;
  IF NOT FOUND OR v_actor IS NULL OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
     OR v_actor NOT IN (v_invite.caller_id,v_invite.receiver_id)
     OR v_invite.status NOT IN ('ringing','accepted') OR v_invite.expires_at<=now()
  THEN RAISE EXCEPTION 'Call invitation unavailable' USING ERRCODE='42501'; END IF;
  IF p_candidate IS NULL OR jsonb_typeof(p_candidate) IS DISTINCT FROM 'object'
    OR jsonb_typeof(p_candidate->'candidate') IS DISTINCT FROM 'string'
    OR p_candidate->>'candidate' NOT LIKE 'candidate:%'
    OR COALESCE(length(p_candidate->>'candidate'),0) NOT BETWEEN 1 AND 2048
    OR octet_length(p_candidate::text)>8192
  THEN RAISE EXCEPTION 'Invalid ICE candidate' USING ERRCODE='22023'; END IF;
  SELECT id INTO v_id FROM public.call_invite_ice
    WHERE call_id=p_call_id AND sender_id=v_actor AND candidate=p_candidate LIMIT 1;
  IF FOUND THEN RETURN v_id; END IF;
  IF (SELECT count(*) FROM public.call_invite_ice WHERE call_id=p_call_id AND sender_id=v_actor)>=128
  THEN RAISE EXCEPTION 'Too many ICE candidates' USING ERRCODE='22023'; END IF;
  INSERT INTO public.call_invite_ice(call_id,sender_id,candidate)
  VALUES(p_call_id,v_actor,p_candidate) RETURNING id INTO v_id;
  RETURN v_id;
END $$;

REVOKE EXECUTE ON FUNCTION public.create_call_invite(uuid,uuid,text,jsonb,uuid) FROM PUBLIC,anon;
REVOKE EXECUTE ON FUNCTION public.transition_call_invite(uuid,text,jsonb,integer) FROM PUBLIC,anon;
REVOKE EXECUTE ON FUNCTION public.add_call_invite_ice(uuid,jsonb) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.create_call_invite(uuid,uuid,text,jsonb,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.transition_call_invite(uuid,text,jsonb,integer) TO authenticated;
GRANT EXECUTE ON FUNCTION public.add_call_invite_ice(uuid,jsonb) TO authenticated;

-- One trusted notification row, created transactionally with the real invite.
CREATE OR REPLACE FUNCTION public.notify_incoming_call_invite()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  PERFORM public.create_notification(NEW.receiver_id,NEW.caller_id,'incoming_call',
    CASE WHEN NEW.call_type='video' THEN 'Incoming video call' ELSE 'Incoming voice call' END,
    'is calling you', '/messages?friend='||NEW.caller_id::text||'&call='||NEW.id::text);
  RETURN NEW;
END $$;
REVOKE EXECUTE ON FUNCTION public.notify_incoming_call_invite() FROM PUBLIC,anon,authenticated;
DROP TRIGGER IF EXISTS on_incoming_call_invite ON public.call_invites;
CREATE TRIGGER on_incoming_call_invite AFTER INSERT ON public.call_invites
FOR EACH ROW EXECUTE FUNCTION public.notify_incoming_call_invite();

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname='supabase_realtime') THEN
    IF NOT EXISTS (SELECT 1 FROM pg_publication_tables WHERE pubname='supabase_realtime' AND schemaname='public' AND tablename='call_invites')
    THEN ALTER PUBLICATION supabase_realtime ADD TABLE public.call_invites; END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_publication_tables WHERE pubname='supabase_realtime' AND schemaname='public' AND tablename='call_invite_ice')
    THEN ALTER PUBLICATION supabase_realtime ADD TABLE public.call_invite_ice; END IF;
  END IF;
END $$;
