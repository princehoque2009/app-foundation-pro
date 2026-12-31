-- Admin-only aggregate snapshot. No private message/note/call payloads,
-- recipient identities, media URLs, close friend memberships or credentials.
CREATE OR REPLACE FUNCTION public.admin_operations_snapshot()
RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE result jsonb;
BEGIN
  IF auth.uid() IS NULL OR NOT public.has_role(auth.uid(), 'admin'::public.app_role)
     OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN
    RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501';
  END IF;
  SELECT jsonb_build_object(
    'as_of', now(),
    'users', (SELECT count(*) FROM public.profiles),
    'verified', (SELECT count(*) FROM public.profiles WHERE is_verified),
    'suspended', (SELECT count(*) FROM public.profiles WHERE is_suspended AND (suspended_until IS NULL OR suspended_until > now())),
    'posts', (SELECT count(*) FROM public.posts),
    'reels', (SELECT count(*) FROM public.posts WHERE is_reel),
    'circles', (SELECT count(*) FROM public.community_groups),
    'active_stories', (SELECT count(*) FROM public.stories WHERE expires_at > now()),
    'active_notes', (SELECT count(*) FROM public.user_notes WHERE expires_at > now()),
    'messages_24h', (SELECT count(*) FROM public.messages WHERE created_at >= now()-interval '24 hours'),
    'calls_24h', (SELECT count(*) FROM public.call_invites WHERE created_at >= now()-interval '24 hours'),
    'pending_reports', (SELECT count(*) FROM public.reports WHERE status='pending'),
    'pending_verifications', (SELECT count(*) FROM public.verification_requests WHERE status='pending'),
    'open_support', (SELECT count(*) FROM public.support_tickets WHERE status IN ('open','in_progress')),
    'active_ads', (SELECT count(*) FROM public.advertisements WHERE is_active),
    'push_registrations', (SELECT count(*) FROM public.push_subscriptions),
    'push_backlog', (SELECT count(*) FROM public.notification_push_jobs WHERE state<>'done'),
    'push_accepted_24h', (SELECT count(*) FROM public.notification_push_jobs WHERE state='done' AND result_code='sent' AND completed_at>=now()-interval '24 hours'),
    'push_not_sent_24h', (SELECT count(*) FROM public.notification_push_jobs WHERE state='done' AND result_code IS DISTINCT FROM 'sent' AND completed_at>=now()-interval '24 hours'),
    'series', (SELECT coalesce(jsonb_agg(jsonb_build_object('date', d.day::date, 'users',
      (SELECT count(*) FROM public.profiles p WHERE p.created_at >= (d.day AT TIME ZONE 'UTC') AND p.created_at < ((d.day+interval '1 day') AT TIME ZONE 'UTC')),
      'posts',(SELECT count(*) FROM public.posts p WHERE p.created_at >= (d.day AT TIME ZONE 'UTC') AND p.created_at < ((d.day+interval '1 day') AT TIME ZONE 'UTC'))) ORDER BY d.day),'[]'::jsonb)
      FROM generate_series(date_trunc('day',now() AT TIME ZONE 'UTC')-interval '6 days',date_trunc('day',now() AT TIME ZONE 'UTC'),interval '1 day') AS d(day)),
    'report_types', (SELECT coalesce(jsonb_agg(jsonb_build_object('type', r.report_type, 'count', r.n) ORDER BY r.n DESC,r.report_type),'[]'::jsonb)
      FROM (SELECT report_type,count(*) AS n FROM public.reports WHERE status='pending' GROUP BY report_type) r)
  ) INTO result;
  RETURN result;
END;
$$;
REVOKE ALL ON FUNCTION public.admin_operations_snapshot() FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_operations_snapshot() TO authenticated;

-- Server-side guard and audit transaction for high-impact admin user actions.
CREATE OR REPLACE FUNCTION public.admin_account_action(p_user_id uuid,p_action text,p_reason text,p_days integer DEFAULT NULL)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); reason text:=btrim(coalesce(p_reason,'')); action_name text; target public.profiles%ROWTYPE;
BEGIN
  IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN
    RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501';
  END IF;
  IF p_user_id=actor THEN RAISE EXCEPTION 'Cannot moderate your own account'; END IF;
  IF length(reason)<3 OR length(reason)>500 THEN RAISE EXCEPTION 'Reason must contain 3–500 characters'; END IF;
  SELECT * INTO target FROM public.profiles WHERE id=p_user_id FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'User not found'; END IF;
  IF p_action IN ('suspend','ban','disable_messaging','disable_posting','disable_group_creation') AND public.has_role(p_user_id,'admin'::public.app_role) THEN
    RAISE EXCEPTION 'An administrator account cannot be restricted';
  END IF;
  CASE p_action
    WHEN 'warn' THEN
      PERFORM public.create_notification(p_user_id,actor,'admin_warning','Account warning',reason,'/notifications');
      action_name:='user_warned';
    WHEN 'suspend' THEN
      IF p_days IS NULL OR p_days NOT IN (1,3,7,14,30) THEN RAISE EXCEPTION 'Invalid suspension duration'; END IF;
      UPDATE public.profiles SET is_suspended=true,suspended_until=now()+make_interval(days=>p_days),suspension_reason=reason WHERE id=p_user_id;
      action_name:='user_suspended';
    WHEN 'ban' THEN
      UPDATE public.profiles SET is_suspended=true,suspended_until=NULL,suspension_reason=reason WHERE id=p_user_id;
      action_name:='user_banned';
    WHEN 'unsuspend' THEN
      UPDATE public.profiles SET is_suspended=false,suspended_until=NULL,suspension_reason=NULL WHERE id=p_user_id;
      action_name:='user_unsuspended';
    WHEN 'disable_messaging' THEN
      UPDATE public.profiles SET messaging_disabled=true WHERE id=p_user_id;
      action_name:='messaging_disabled';
    WHEN 'enable_messaging' THEN
      UPDATE public.profiles SET messaging_disabled=false WHERE id=p_user_id;
      action_name:='messaging_enabled';
    WHEN 'disable_posting' THEN
      UPDATE public.profiles SET posting_disabled=true WHERE id=p_user_id;
      action_name:='posting_disabled';
    WHEN 'enable_posting' THEN
      UPDATE public.profiles SET posting_disabled=false WHERE id=p_user_id;
      action_name:='posting_enabled';
    WHEN 'disable_group_creation' THEN
      UPDATE public.profiles SET can_create_groups=false WHERE id=p_user_id;
      action_name:='group_creation_disabled';
    WHEN 'enable_group_creation' THEN
      UPDATE public.profiles SET can_create_groups=true WHERE id=p_user_id;
      action_name:='group_creation_enabled';
    WHEN 'remove_verification' THEN
      UPDATE public.profiles SET is_verified=false WHERE id=p_user_id;
      action_name:='verification_removed';
    ELSE RAISE EXCEPTION 'Unsupported account action';
  END CASE;
  INSERT INTO public.admin_logs(admin_id,action_type,target_id,target_type,details)
  VALUES(actor,action_name,p_user_id,'user',jsonb_build_object('reason',reason,'days',CASE WHEN p_action='suspend' THEN p_days ELSE NULL END));
END;
$$;
REVOKE ALL ON FUNCTION public.admin_account_action(uuid,text,text,integer) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_account_action(uuid,text,text,integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_change_role(p_user_id uuid,p_role public.app_role,p_add boolean,p_reason text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); reason text:=btrim(coalesce(p_reason,''));
BEGIN
  -- Serialize role changes, then re-check actor; two admins cannot remove each other concurrently.
  PERFORM pg_advisory_xact_lock(27110301);
  IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN
    RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501';
  END IF;
  IF p_user_id=actor THEN RAISE EXCEPTION 'Cannot change your own roles'; END IF;
  IF p_role::text NOT IN ('admin','moderator','advisor','support') OR p_add IS NULL THEN RAISE EXCEPTION 'Unsupported role'; END IF;
  IF length(reason)<3 OR length(reason)>500 THEN RAISE EXCEPTION 'Reason must contain 3–500 characters'; END IF;
  PERFORM 1 FROM public.profiles WHERE id=p_user_id FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'User not found'; END IF;
  IF p_add THEN
    INSERT INTO public.user_roles(user_id,role) VALUES(p_user_id,p_role) ON CONFLICT DO NOTHING;
  ELSE
    IF p_role::text='admin' AND (SELECT count(*) FROM public.user_roles WHERE role='admin'::public.app_role)<=1 THEN
      RAISE EXCEPTION 'At least one administrator is required';
    END IF;
    DELETE FROM public.user_roles WHERE user_id=p_user_id AND role=p_role;
  END IF;
  IF NOT FOUND THEN RAISE EXCEPTION 'Role already in requested state'; END IF;
  INSERT INTO public.admin_logs(admin_id,action_type,target_id,target_type,details)
  VALUES(actor,CASE WHEN p_add THEN 'role_assigned' ELSE 'role_removed' END,p_user_id,'user',jsonb_build_object('role',p_role,'reason',reason));
END;
$$;
REVOKE ALL ON FUNCTION public.admin_change_role(uuid,public.app_role,boolean,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_change_role(uuid,public.app_role,boolean,text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_resolve_report(p_report_id uuid,p_status text,p_notes text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); notes text:=btrim(coalesce(p_notes,''));
BEGIN
  IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN
    RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501';
  END IF;
  IF p_status NOT IN ('reviewed','resolved','dismissed') OR length(notes)<3 OR length(notes)>500 THEN RAISE EXCEPTION 'Choose a report outcome and provide a reason (3–500 characters)'; END IF;
  UPDATE public.reports SET status=p_status,admin_notes=notes,updated_at=now() WHERE id=p_report_id AND (status='pending' OR (status='reviewed' AND p_status IN ('resolved','dismissed')));
  IF NOT FOUND THEN RAISE EXCEPTION 'Report no longer open'; END IF;
  INSERT INTO public.admin_logs(admin_id,action_type,target_id,target_type,details)
  VALUES(actor,'report_'||p_status,p_report_id,'report',jsonb_build_object('notes',notes));
END;
$$;
REVOKE ALL ON FUNCTION public.admin_resolve_report(uuid,text,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_resolve_report(uuid,text,text) TO authenticated;

-- Restrict actor-owned publishing only: no change to RLS visibility, no
-- participant/Close Friends data access, and no impact on system-generated
-- notifications or service-role maintenance (no authenticated actor).
CREATE OR REPLACE FUNCTION public.enforce_account_publish_restrictions()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); owner_id uuid; p public.profiles%ROWTYPE; global_enabled text;
BEGIN
  IF actor IS NULL THEN RETURN NEW; END IF;
  owner_id:=(to_jsonb(NEW)->>TG_ARGV[0])::uuid;
  IF actor IS DISTINCT FROM owner_id THEN RETURN NEW; END IF;
  SELECT * INTO p FROM public.profiles WHERE id=actor;
  IF NOT FOUND THEN RAISE EXCEPTION 'Account profile unavailable' USING ERRCODE='42501'; END IF;
  IF p.is_suspended AND (p.suspended_until IS NULL OR p.suspended_until>now()) THEN
    RAISE EXCEPTION 'Account suspended' USING ERRCODE='42501';
  END IF;
  IF TG_ARGV[1]='messaging' AND p.messaging_disabled THEN
    RAISE EXCEPTION 'Messaging restricted by an administrator' USING ERRCODE='42501';
  END IF;
  IF TG_ARGV[1]='posting' AND p.posting_disabled THEN
    RAISE EXCEPTION 'Posting restricted by an administrator' USING ERRCODE='42501';
  END IF;
  IF TG_ARGV[1]='groups' AND p.can_create_groups IS FALSE THEN
    RAISE EXCEPTION 'Circle creation restricted by an administrator' USING ERRCODE='42501';
  END IF;
  IF TG_NARGS>=3 AND NOT public.has_role(actor,'admin'::public.app_role) THEN
    SELECT setting_value #>> '{}' INTO global_enabled FROM public.app_settings WHERE setting_key=TG_ARGV[2];
    IF global_enabled='false' THEN RAISE EXCEPTION 'This feature has been temporarily disabled' USING ERRCODE='42501'; END IF;
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.enforce_account_publish_restrictions() FROM PUBLIC,anon,authenticated;
DROP TRIGGER IF EXISTS enforce_admin_post_restrictions ON public.posts;
CREATE TRIGGER enforce_admin_post_restrictions BEFORE INSERT ON public.posts FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('user_id','posting','posting_enabled');
DROP TRIGGER IF EXISTS enforce_admin_circle_post_restrictions ON public.community_group_posts;
CREATE TRIGGER enforce_admin_circle_post_restrictions BEFORE INSERT ON public.community_group_posts FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('user_id','posting','posting_enabled');
DROP TRIGGER IF EXISTS enforce_admin_story_restrictions ON public.stories;
CREATE TRIGGER enforce_admin_story_restrictions BEFORE INSERT ON public.stories FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('user_id','posting','stories_enabled');
DROP TRIGGER IF EXISTS enforce_admin_message_restrictions ON public.messages;
CREATE TRIGGER enforce_admin_message_restrictions BEFORE INSERT ON public.messages FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('sender_id','messaging','messaging_enabled');
DROP TRIGGER IF EXISTS enforce_admin_call_restrictions ON public.call_invites;
CREATE TRIGGER enforce_admin_call_restrictions BEFORE INSERT ON public.call_invites FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('caller_id','messaging','calls_enabled');
DROP TRIGGER IF EXISTS enforce_admin_circle_creation ON public.community_groups;
CREATE TRIGGER enforce_admin_circle_creation BEFORE INSERT ON public.community_groups FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('created_by','groups');
DROP TRIGGER IF EXISTS enforce_admin_note_restrictions ON public.user_notes;
CREATE TRIGGER enforce_admin_note_restrictions BEFORE INSERT OR UPDATE OF content,expires_at,audience,emoji,music ON public.user_notes FOR EACH ROW EXECUTE FUNCTION public.enforce_account_publish_restrictions('user_id','posting','posting_enabled');

-- Ordinary profile edits must not clear moderation flags or grant a verified
-- badge, even though the owner has UPDATE on their own profile.
CREATE OR REPLACE FUNCTION public.guard_profile_admin_fields()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); changed boolean;
BEGIN
  IF actor IS NULL THEN RETURN NEW; END IF;
  IF TG_OP='INSERT' THEN
    changed:=coalesce(NEW.is_suspended,false) OR NEW.suspended_until IS NOT NULL OR NEW.suspension_reason IS NOT NULL
      OR coalesce(NEW.messaging_disabled,false) OR coalesce(NEW.posting_disabled,false)
      OR NEW.can_create_groups IS DISTINCT FROM true OR coalesce(NEW.is_verified,false);
  ELSE
    changed:=(NEW.is_suspended,NEW.suspended_until,NEW.suspension_reason,NEW.messaging_disabled,NEW.posting_disabled,NEW.can_create_groups,NEW.is_verified)
      IS DISTINCT FROM (OLD.is_suspended,OLD.suspended_until,OLD.suspension_reason,OLD.messaging_disabled,OLD.posting_disabled,OLD.can_create_groups,OLD.is_verified);
  END IF;
  IF changed AND actor=NEW.id THEN
    RAISE EXCEPTION 'Own account moderation fields are protected' USING ERRCODE='42501';
  END IF;
  IF changed AND TG_OP='UPDATE' AND public.has_role(NEW.id,'admin'::public.app_role)
    AND ((coalesce(NEW.is_suspended,false) AND NEW.is_suspended IS DISTINCT FROM OLD.is_suspended)
      OR (coalesce(NEW.messaging_disabled,false) AND NEW.messaging_disabled IS DISTINCT FROM OLD.messaging_disabled)
      OR (coalesce(NEW.posting_disabled,false) AND NEW.posting_disabled IS DISTINCT FROM OLD.posting_disabled)
      OR (NEW.can_create_groups IS FALSE AND NEW.can_create_groups IS DISTINCT FROM OLD.can_create_groups))
  THEN RAISE EXCEPTION 'An administrator account cannot be restricted' USING ERRCODE='42501'; END IF;
  IF changed AND NOT public.has_role(actor,'admin'::public.app_role) THEN
    IF TG_OP='UPDATE' AND actor<>NEW.id AND public.has_role(actor,'moderator'::public.app_role) THEN
      IF NEW.is_verified IS DISTINCT FROM OLD.is_verified OR NEW.can_create_groups IS DISTINCT FROM OLD.can_create_groups THEN
        RAISE EXCEPTION 'Account moderation fields are protected' USING ERRCODE='42501';
      END IF;
    ELSE RAISE EXCEPTION 'Account moderation fields are protected' USING ERRCODE='42501'; END IF;
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.guard_profile_admin_fields() FROM PUBLIC,anon,authenticated;
DROP TRIGGER IF EXISTS guard_profile_admin_fields ON public.profiles;
CREATE TRIGGER guard_profile_admin_fields BEFORE INSERT OR UPDATE ON public.profiles FOR EACH ROW EXECUTE FUNCTION public.guard_profile_admin_fields();

-- No direct client is using role mutations in the active UI. All browser role writes now use the audited RPC.
REVOKE INSERT,UPDATE,DELETE ON public.user_roles FROM PUBLIC,anon,authenticated;

CREATE OR REPLACE FUNCTION public.admin_set_operational_setting(p_key text,p_enabled boolean,p_reason text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); reason text:=btrim(coalesce(p_reason,''));
BEGIN
 IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501'; END IF;
 IF p_key NOT IN ('maintenance_mode','messaging_enabled','posting_enabled','stories_enabled','calls_enabled') OR p_enabled IS NULL OR length(reason)<3 OR length(reason)>500 THEN RAISE EXCEPTION 'Invalid operational setting or reason'; END IF;
 UPDATE public.app_settings SET setting_value=to_jsonb(p_enabled::text),updated_at=now(),updated_by=actor WHERE setting_key=p_key;
 IF NOT FOUND THEN RAISE EXCEPTION 'Setting unavailable'; END IF;
 INSERT INTO public.admin_logs(admin_id,action_type,target_type,details) VALUES(actor,'setting_'||p_key||'_updated','setting',jsonb_build_object('key',p_key,'value',p_enabled,'reason',reason));
END;
$$;
REVOKE ALL ON FUNCTION public.admin_set_operational_setting(text,boolean,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_set_operational_setting(text,boolean,text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_process_verification(p_request_id uuid,p_approved boolean,p_notes text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); reason text:=btrim(coalesce(p_notes,'')); target uuid;
BEGIN
 IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501'; END IF;
 IF p_approved IS NULL OR length(reason)<3 OR length(reason)>500 THEN RAISE EXCEPTION 'Provide a decision reason (3–500 characters)'; END IF;
 UPDATE public.verification_requests SET status=CASE WHEN p_approved THEN 'approved' ELSE 'rejected' END,admin_notes=reason,updated_at=now() WHERE id=p_request_id AND status='pending' RETURNING user_id INTO target;
 IF NOT FOUND THEN RAISE EXCEPTION 'Request is no longer pending'; END IF;
 IF target=actor THEN RAISE EXCEPTION 'Cannot approve or reject your own verification'; END IF;
 IF p_approved THEN UPDATE public.profiles SET is_verified=true WHERE id=target; IF NOT FOUND THEN RAISE EXCEPTION 'Account not found'; END IF; END IF;
 PERFORM public.create_notification(target,actor,CASE WHEN p_approved THEN 'verification_approved' ELSE 'verification_rejected' END,'Verification update',CASE WHEN p_approved THEN 'Your account is verified.' ELSE 'Your verification request was not approved. '||reason END,'/profile');
 INSERT INTO public.admin_logs(admin_id,action_type,target_id,target_type,details) VALUES(actor,CASE WHEN p_approved THEN 'verification_approved' ELSE 'verification_rejected' END,p_request_id,'verification_request',jsonb_build_object('reason',reason,'userId',target));
END;
$$;
REVOKE ALL ON FUNCTION public.admin_process_verification(uuid,boolean,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_process_verification(uuid,boolean,text) TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_respond_to_support(p_ticket_id uuid,p_response text,p_status text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); response text:=btrim(coalesce(p_response,'')); target uuid;
BEGIN
 IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501'; END IF;
 IF p_status NOT IN ('in_progress','resolved','closed') OR length(response)<3 OR length(response)>2000 THEN RAISE EXCEPTION 'Provide a response (3–2000 characters) and valid status'; END IF;
 UPDATE public.support_tickets SET admin_response=response,status=p_status,updated_at=now() WHERE id=p_ticket_id AND status IN ('open','in_progress') RETURNING user_id INTO target;
 IF NOT FOUND THEN RAISE EXCEPTION 'Ticket is no longer open'; END IF;
 PERFORM public.create_notification(target,actor,'support_response','Support response','Your support ticket has received a response.','/help?tab=support');
 INSERT INTO public.admin_logs(admin_id,action_type,target_id,target_type,details) VALUES(actor,'support_response',p_ticket_id,'support_ticket',jsonb_build_object('status',p_status));
END;
$$;
REVOKE ALL ON FUNCTION public.admin_respond_to_support(uuid,text,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_respond_to_support(uuid,text,text) TO authenticated;
