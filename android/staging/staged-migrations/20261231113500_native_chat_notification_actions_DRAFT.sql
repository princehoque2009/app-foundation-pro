-- PRIVATE DRAFT. Apply after the native/private group-chat migration and
-- existing trusted notification pipeline are verified. No content is copied
-- into notifications or FCM. Exact source association is server-generated.
CREATE TABLE IF NOT EXISTS public.native_chat_notification_links(
  notification_id uuid PRIMARY KEY REFERENCES public.notifications(id) ON DELETE CASCADE,
  message_id uuid NOT NULL, conversation_id uuid NOT NULL,
  sender_id uuid NOT NULL, recipient_id uuid NOT NULL, is_group boolean NOT NULL
);
ALTER TABLE public.native_chat_notification_links ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_chat_notification_links FROM PUBLIC,anon,authenticated,service_role;

-- One successful inline reply per source notification, independently of app
-- process, retries, duplicate PendingIntent delivery or message deletion.
CREATE TABLE IF NOT EXISTS public.native_chat_notification_replies(
  notification_id uuid PRIMARY KEY REFERENCES public.native_chat_notification_links(notification_id) ON DELETE CASCADE,
  reply_id uuid NOT NULL UNIQUE, created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.native_chat_notification_replies ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_chat_notification_replies FROM PUBLIC,anon,authenticated,service_role;

CREATE OR REPLACE FUNCTION public.notify_new_message()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE recipient uuid; notice uuid;
BEGIN
  IF NEW.message_type='call_log' OR COALESCE(NEW.is_deleted,false) THEN RETURN NEW; END IF;
  IF NOT EXISTS(SELECT 1 FROM public.conversation_participants p WHERE p.conversation_id=NEW.conversation_id AND p.user_id=NEW.sender_id) THEN RETURN NEW; END IF;
  FOR recipient IN SELECT DISTINCT p.user_id FROM public.conversation_participants p WHERE p.conversation_id=NEW.conversation_id AND p.user_id<>NEW.sender_id LOOP
    IF NOT EXISTS(SELECT 1 FROM public.blocked_users b WHERE (b.user_id=recipient AND b.blocked_user_id=NEW.sender_id) OR (b.user_id=NEW.sender_id AND b.blocked_user_id=recipient)) THEN
      notice:=public.create_notification(recipient,NEW.sender_id,'message','New message','sent you a message','/messages?conversation='||NEW.conversation_id::text||'&message='||NEW.id::text);
      IF notice IS NOT NULL THEN
        INSERT INTO public.native_chat_notification_links VALUES(notice,NEW.id,NEW.conversation_id,NEW.sender_id,recipient,false);
      END IF;
    END IF;
  END LOOP;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.notify_new_message() FROM PUBLIC,anon,authenticated;

-- Group counterpart, matching the staged group-message trigger.
CREATE OR REPLACE FUNCTION private.touch_group_chat()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE recipient uuid;notice uuid;
BEGIN
  UPDATE public.chat_groups SET updated_at=now() WHERE id=NEW.group_id;
  FOR recipient IN SELECT p.user_id FROM public.chat_group_members p WHERE p.group_id=NEW.group_id AND p.user_id<>NEW.sender_id LOOP
    IF NOT EXISTS(SELECT 1 FROM public.blocked_users b WHERE (b.user_id=recipient AND b.blocked_user_id=NEW.sender_id) OR (b.user_id=NEW.sender_id AND b.blocked_user_id=recipient)) THEN
      notice:=public.create_notification(recipient,NEW.sender_id,'message','Group message','New group message','/groups/'||NEW.group_id::text||'?message='||NEW.id::text);
      IF notice IS NOT NULL THEN INSERT INTO public.native_chat_notification_links VALUES(notice,NEW.id,NEW.group_id,NEW.sender_id,recipient,true); END IF;
    END IF;
  END LOOP;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.touch_group_chat() FROM PUBLIC,anon,authenticated;

-- A private context helper cannot be invoked by client roles. Re-check the
-- exact recipient, genuine trusted mapping, both participants, blocked
-- relationships, active account and original message existence on EVERY call.
CREATE OR REPLACE FUNCTION private.native_chat_notification_context(p_notice uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor(); l record; content_value text; media text; deleted boolean; got_read boolean; message_kind text; sender_name text; group_name text;
BEGIN
  IF actor IS NULL OR NOT EXISTS(SELECT 1 FROM public.profiles p WHERE p.id=actor AND NOT (COALESCE(p.is_suspended,false) AND (p.suspended_until IS NULL OR p.suspended_until>now()))) THEN RETURN NULL; END IF;
  SELECT nl.*,n.is_read AS notice_read INTO l FROM public.native_chat_notification_links nl
    JOIN public.notifications n ON n.id=nl.notification_id
    WHERE nl.notification_id=p_notice AND nl.recipient_id=actor AND n.user_id=actor AND n.type='message' AND n.from_user_id=nl.sender_id;
  IF NOT FOUND OR l.sender_id=actor THEN RETURN NULL; END IF;
  IF EXISTS(SELECT 1 FROM public.blocked_users b WHERE (b.user_id=actor AND b.blocked_user_id=l.sender_id) OR (b.user_id=l.sender_id AND b.blocked_user_id=actor)) THEN RETURN NULL; END IF;
  IF l.is_group THEN
    IF NOT EXISTS(SELECT 1 FROM public.chat_group_members p WHERE p.group_id=l.conversation_id AND p.user_id=actor)
      OR NOT EXISTS(SELECT 1 FROM public.chat_group_members p WHERE p.group_id=l.conversation_id AND p.user_id=l.sender_id) THEN RETURN NULL; END IF;
    SELECT m.content,m.media_type,m.is_deleted,m.message_type INTO content_value,media,deleted,message_kind
      FROM public.chat_group_messages m WHERE m.id=l.message_id AND m.group_id=l.conversation_id AND m.sender_id=l.sender_id;
    IF NOT FOUND OR COALESCE(deleted,false) THEN RETURN NULL; END IF;
    SELECT g.name INTO group_name FROM public.chat_groups g WHERE g.id=l.conversation_id;
    got_read:=COALESCE(l.notice_read,false);
  ELSE
    IF (SELECT count(*) FROM public.conversation_participants p WHERE p.conversation_id=l.conversation_id)<>2
      OR NOT EXISTS(SELECT 1 FROM public.conversation_participants p WHERE p.conversation_id=l.conversation_id AND p.user_id=actor)
      OR NOT EXISTS(SELECT 1 FROM public.conversation_participants p WHERE p.conversation_id=l.conversation_id AND p.user_id=l.sender_id) THEN RETURN NULL; END IF;
    SELECT m.content,m.media_type,m.is_deleted,m.message_type,m.is_read INTO content_value,media,deleted,message_kind,got_read
      FROM public.messages m WHERE m.id=l.message_id AND m.conversation_id=l.conversation_id AND m.sender_id=l.sender_id;
    IF NOT FOUND OR COALESCE(deleted,false) OR message_kind='call_log' THEN RETURN NULL; END IF;
  END IF;
  SELECT COALESCE(NULLIF(p.display_name,''),NULLIF(p.username,''),'Prangon member') INTO sender_name FROM public.profiles p WHERE p.id=l.sender_id;
  RETURN jsonb_build_object('notification_id',l.notification_id,'message_id',l.message_id,'conversation_id',l.conversation_id,'sender_id',l.sender_id,
    'recipient_id',actor,'is_group',l.is_group,'group_name',group_name,'sender_name',sender_name,'content',content_value,'media_type',media,
    'read',COALESCE(got_read,false) OR COALESCE(l.notice_read,false));
END;
$$;
REVOKE ALL ON FUNCTION private.native_chat_notification_context(uuid) FROM PUBLIC,anon,authenticated,service_role;

CREATE OR REPLACE FUNCTION public.get_native_chat_notification_context(p_notification_id uuid)
RETURNS jsonb LANGUAGE sql SECURITY DEFINER SET search_path='' AS $$
  SELECT private.native_chat_notification_context(p_notification_id)
$$;
REVOKE ALL ON FUNCTION public.get_native_chat_notification_context(uuid) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.get_native_chat_notification_context(uuid) TO authenticated;

-- Like is an idempotent setter, NOT toggle. Same lock key as regular chat
-- reaction RPC so duplicate delivery or concurrent tap cannot remove it.
CREATE OR REPLACE FUNCTION public.like_native_chat_notification(p_notification_id uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor(); ctx jsonb; target uuid; grp boolean;
BEGIN
  ctx:=private.native_chat_notification_context(p_notification_id);
  IF ctx IS NULL OR actor IS NULL THEN RAISE EXCEPTION 'Message unavailable' USING ERRCODE='42501'; END IF;
  target:=(ctx->>'message_id')::uuid;grp:=(ctx->>'is_group')::boolean;
  PERFORM pg_advisory_xact_lock(hashtextextended(actor::text||':'||target::text,0));
  ctx:=private.native_chat_notification_context(p_notification_id);
  IF ctx IS NULL OR NOT private.chat_can_send(grp) THEN RAISE EXCEPTION 'Reaction unavailable' USING ERRCODE='42501'; END IF;
  IF grp THEN
    INSERT INTO public.chat_group_message_reactions(message_id,user_id,reaction) VALUES(target,actor,'👍')
      ON CONFLICT(message_id,user_id) DO UPDATE SET reaction='👍' WHERE public.chat_group_message_reactions.reaction<>'👍';
  ELSE
    DELETE FROM public.message_reactions WHERE message_id=target AND user_id=actor AND reaction<>'👍';
    INSERT INTO public.message_reactions(message_id,user_id,reaction) VALUES(target,actor,'👍') ON CONFLICT(message_id,user_id,reaction) DO NOTHING;
  END IF;
  UPDATE public.notifications SET is_read=true WHERE id=p_notification_id AND user_id=actor;
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION public.like_native_chat_notification(uuid) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.like_native_chat_notification(uuid) TO authenticated;

-- Exact recipient-authorized inline reply. Ciphertext is generated on-device.
-- Atomic mapping guarantees one reply per notification; repeated send returns
-- the previously confirmed ID rather than creating a second message.
CREATE OR REPLACE FUNCTION public.reply_native_chat_notification(p_notification_id uuid,p_cipher text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor();ctx jsonb;target uuid;conv uuid;grp boolean;reply_id_value uuid;
BEGIN
  IF p_cipher IS NULL OR length(p_cipher)>30000 OR p_cipher !~ '^enc:v1:[A-Za-z0-9+/]+={0,2}$' THEN RAISE EXCEPTION 'Invalid encrypted reply' USING ERRCODE='22023'; END IF;
  ctx:=private.native_chat_notification_context(p_notification_id);
  IF ctx IS NULL OR actor IS NULL THEN RAISE EXCEPTION 'Message unavailable' USING ERRCODE='42501'; END IF;
  PERFORM pg_advisory_xact_lock(hashtextextended(actor::text||':native-reply:'||p_notification_id::text,0));
  ctx:=private.native_chat_notification_context(p_notification_id);
  IF ctx IS NULL THEN RAISE EXCEPTION 'Message unavailable' USING ERRCODE='42501'; END IF;
  target:=(ctx->>'message_id')::uuid;conv:=(ctx->>'conversation_id')::uuid;grp:=(ctx->>'is_group')::boolean;
  IF NOT private.chat_can_send(grp) THEN RAISE EXCEPTION 'Messaging unavailable' USING ERRCODE='42501'; END IF;
  SELECT r.reply_id INTO reply_id_value FROM public.native_chat_notification_replies r WHERE r.notification_id=p_notification_id;
  IF FOUND THEN RETURN reply_id_value; END IF;
  reply_id_value:=gen_random_uuid();
  IF grp THEN
    INSERT INTO public.chat_group_messages(id,group_id,sender_id,content,message_type,reply_to_id) VALUES(reply_id_value,conv,actor,p_cipher,'text',target);
  ELSE
    INSERT INTO public.messages(id,conversation_id,sender_id,content,message_type,reply_to_id) VALUES(reply_id_value,conv,actor,p_cipher,'text',target);
    UPDATE public.conversations SET updated_at=now() WHERE id=conv;
  END IF;
  INSERT INTO public.native_chat_notification_replies(notification_id,reply_id) VALUES(p_notification_id,reply_id_value);
  UPDATE public.notifications SET is_read=true WHERE id=p_notification_id AND user_id=actor;
  RETURN reply_id_value;
END;
$$;
REVOKE ALL ON FUNCTION public.reply_native_chat_notification(uuid,text) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.reply_native_chat_notification(uuid,text) TO authenticated;
NOTIFY pgrst,'reload schema';
