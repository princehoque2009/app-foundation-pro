-- Optional TURN issuance budget. No provider credentials are stored in SQL.
-- The Edge function verifies auth.getUser and calls this service-only RPC.
CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC;
CREATE TABLE IF NOT EXISTS private.turn_credential_requests(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 actor_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
 call_id uuid NOT NULL,
 requested_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE private.turn_credential_requests ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON private.turn_credential_requests FROM PUBLIC,anon,authenticated,service_role;
CREATE INDEX IF NOT EXISTS turn_credential_actor_time_idx ON private.turn_credential_requests(actor_id,requested_at DESC);
CREATE INDEX IF NOT EXISTS turn_credential_call_idx ON private.turn_credential_requests(actor_id,call_id,requested_at DESC);
CREATE INDEX IF NOT EXISTS turn_credential_gc_idx ON private.turn_credential_requests(requested_at);

CREATE OR REPLACE FUNCTION public.reserve_turn_credential(p_actor uuid,p_call_id uuid,p_peer uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE invite public.call_invites%ROWTYPE;
BEGIN
 IF p_actor IS NULL OR p_call_id IS NULL OR p_peer IS NULL OR p_actor=p_peer THEN RETURN 'forbidden'; END IF;
 -- Edge identity was verified by Supabase Auth; service-only grant below.
 IF NOT EXISTS(SELECT 1 FROM public.profiles p WHERE id=p_actor
   AND NOT COALESCE(messaging_disabled,false)
   AND NOT (COALESCE(is_suspended,false) AND (suspended_until IS NULL OR suspended_until>now())))
 OR NOT EXISTS(SELECT 1 FROM public.profiles WHERE id=p_peer)
 OR EXISTS(SELECT 1 FROM public.blocked_users WHERE
   (user_id=p_actor AND blocked_user_id=p_peer) OR (user_id=p_peer AND blocked_user_id=p_actor))
 THEN RETURN 'forbidden'; END IF;

 -- Serialize rate check and insert so parallel Edge requests cannot bypass it.
 PERFORM pg_advisory_xact_lock(hashtextextended('turn-credential:'||p_actor::text,0));
 SELECT * INTO invite FROM public.call_invites WHERE id=p_call_id;
 IF FOUND THEN
   -- Existing active invite: receiver need not follow caller. Both parties and
   -- the matching peer are fixed by stored invite; caller cannot spoof another.
   IF invite.status NOT IN ('ringing','accepted') OR invite.expires_at<=now()
     OR NOT ((invite.caller_id=p_actor AND invite.receiver_id=p_peer)
          OR (invite.receiver_id=p_actor AND invite.caller_id=p_peer))
   THEN RETURN 'forbidden'; END IF;
 ELSE
   -- Prospective caller needs ICE configuration BEFORE an offer can exist.
   -- Match actual create_call_invite eligibility, without creating a fake row.
   IF NOT EXISTS(SELECT 1 FROM public.friendships WHERE user_id=p_actor AND friend_id=p_peer)
      OR (NOT public.has_role(p_actor,'admin'::public.app_role) AND EXISTS(
        SELECT 1 FROM public.app_settings WHERE setting_key='calls_enabled' AND setting_value #>> '{}'='false'))
      OR EXISTS(SELECT 1 FROM public.call_invites WHERE status IN ('ringing','accepted') AND expires_at>now()
        AND (caller_id IN (p_actor,p_peer) OR receiver_id IN (p_actor,p_peer)))
   THEN RETURN 'forbidden'; END IF;
 END IF;
 IF (SELECT count(*) FROM private.turn_credential_requests WHERE actor_id=p_actor AND requested_at>now()-interval '2 minutes')>=8
 OR (SELECT count(*) FROM private.turn_credential_requests WHERE actor_id=p_actor AND requested_at>now()-interval '24 hours')>=60
 OR (SELECT count(*) FROM private.turn_credential_requests WHERE actor_id=p_actor AND call_id=p_call_id AND requested_at>now()-interval '24 hours')>=3
 THEN RETURN 'limited'; END IF;
 INSERT INTO private.turn_credential_requests(actor_id,call_id) VALUES(p_actor,p_call_id);
 -- Bounded opportunistic pruning; ledger contains only IDs and timestamps.
 DELETE FROM private.turn_credential_requests WHERE id IN
  (SELECT id FROM private.turn_credential_requests WHERE requested_at<now()-interval '2 days' ORDER BY requested_at LIMIT 250);
 RETURN 'allowed';
END;
$$;
REVOKE ALL ON FUNCTION public.reserve_turn_credential(uuid,uuid,uuid) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.reserve_turn_credential(uuid,uuid,uuid) TO service_role;
