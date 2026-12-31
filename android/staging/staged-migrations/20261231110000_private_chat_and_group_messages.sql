-- Native/web group messaging and private chat attachments. Additive group
-- message history; existing memberships and legacy public attachment URLs kept.
CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC;
GRANT USAGE ON SCHEMA private TO authenticated,anon;

CREATE OR REPLACE FUNCTION private.chat_actor()
RETURNS uuid LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT CASE WHEN NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN auth.uid() ELSE NULL END
$$;
CREATE OR REPLACE FUNCTION private.chat_group_member(p_group uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT EXISTS(SELECT 1 FROM public.chat_group_members WHERE group_id=p_group AND user_id=private.chat_actor())
$$;
CREATE OR REPLACE FUNCTION private.chat_group_admin(p_group uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT EXISTS(SELECT 1 FROM public.chat_group_members WHERE group_id=p_group AND user_id=private.chat_actor() AND role='admin')
$$;
CREATE OR REPLACE FUNCTION private.chat_group_creator(p_group uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT EXISTS(SELECT 1 FROM public.chat_groups WHERE id=p_group AND created_by=private.chat_actor())
$$;
CREATE OR REPLACE FUNCTION private.chat_group_empty(p_group uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT NOT EXISTS(SELECT 1 FROM public.chat_group_members WHERE group_id=p_group)
$$;
CREATE OR REPLACE FUNCTION private.chat_contact_allowed(p_user uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_actor() IS NOT NULL AND p_user<>private.chat_actor()
   AND EXISTS (SELECT 1 FROM public.friendships WHERE user_id=private.chat_actor() AND friend_id=p_user)
   AND NOT EXISTS (SELECT 1 FROM public.blocked_users
    WHERE (user_id=private.chat_actor() AND blocked_user_id=p_user) OR (user_id=p_user AND blocked_user_id=private.chat_actor()))
$$;
CREATE OR REPLACE FUNCTION private.chat_can_send(p_group boolean)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_actor() IS NOT NULL AND EXISTS (
  SELECT 1 FROM public.profiles WHERE id=private.chat_actor()
    AND NOT COALESCE(messaging_disabled,false)
    AND NOT (COALESCE(is_suspended,false) AND (suspended_until IS NULL OR suspended_until>now()))
 ) AND (public.has_role(private.chat_actor(),'admin'::public.app_role) OR NOT EXISTS(SELECT 1 FROM public.app_settings WHERE setting_key IN ('messaging_enabled',CASE WHEN p_group THEN 'group_chats_enabled' ELSE 'messaging_enabled' END) AND setting_value #>> '{}'='false'))
$$;
CREATE OR REPLACE FUNCTION private.chat_can_create_group()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_can_send(true) AND EXISTS (SELECT 1 FROM public.profiles WHERE id=private.chat_actor() AND COALESCE(can_create_groups,true))
$$;
REVOKE ALL ON FUNCTION private.chat_actor(),private.chat_group_member(uuid),private.chat_group_admin(uuid),private.chat_group_creator(uuid),private.chat_group_empty(uuid),private.chat_contact_allowed(uuid),private.chat_can_send(boolean),private.chat_can_create_group() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.chat_actor(),private.chat_group_member(uuid),private.chat_group_admin(uuid),private.chat_group_creator(uuid),private.chat_group_empty(uuid),private.chat_contact_allowed(uuid),private.chat_can_send(boolean),private.chat_can_create_group() TO authenticated,anon;

-- Replace recursive group membership policies, preserving old UI creation flow.
DROP POLICY IF EXISTS "Users can create groups" ON public.chat_groups;
DROP POLICY IF EXISTS "Group members can view groups" ON public.chat_groups;
DROP POLICY IF EXISTS "Group admins can update groups" ON public.chat_groups;
DROP POLICY IF EXISTS "Group admins can delete groups" ON public.chat_groups;
DROP POLICY IF EXISTS "Group admins can manage members" ON public.chat_group_members;
DROP POLICY IF EXISTS "Members can view group members" ON public.chat_group_members;
DROP POLICY IF EXISTS "Users can leave groups" ON public.chat_group_members;
CREATE POLICY "Chat group creation" ON public.chat_groups FOR INSERT TO authenticated WITH CHECK(created_by=private.chat_actor() AND private.chat_can_create_group());
CREATE POLICY "Chat group metadata" ON public.chat_groups FOR SELECT TO authenticated USING(private.chat_group_member(id) OR created_by=private.chat_actor());
CREATE POLICY "Chat group admin update" ON public.chat_groups FOR UPDATE TO authenticated USING(private.chat_group_admin(id)) WITH CHECK(private.chat_group_admin(id));
CREATE POLICY "Chat group admin delete" ON public.chat_groups FOR DELETE TO authenticated USING(private.chat_group_admin(id) OR (created_by=private.chat_actor() AND private.chat_group_empty(id)));
CREATE POLICY "Chat members view own groups" ON public.chat_group_members FOR SELECT TO authenticated USING(private.chat_group_member(group_id));
CREATE POLICY "Chat group member addition" ON public.chat_group_members FOR INSERT TO authenticated WITH CHECK(
 (user_id=private.chat_actor() AND role='admin' AND private.chat_group_creator(group_id) AND private.chat_group_empty(group_id) AND private.chat_can_create_group())
 OR (private.chat_group_admin(group_id) AND private.chat_can_send(true) AND private.chat_contact_allowed(user_id) AND role='member'));
CREATE POLICY "Chat group member removal" ON public.chat_group_members FOR DELETE TO authenticated USING(user_id=private.chat_actor() OR private.chat_group_admin(group_id));
-- No unguarded role escalation or membership relocation.
REVOKE UPDATE ON public.chat_group_members FROM PUBLIC,anon,authenticated;
-- Only metadata may be edited; creator and identity immutable.
REVOKE UPDATE ON public.chat_groups FROM PUBLIC,anon,authenticated;
GRANT UPDATE(name,description,avatar_url,updated_at) ON public.chat_groups TO authenticated;

CREATE OR REPLACE FUNCTION public.create_chat_group(p_id uuid,p_name text,p_description text,p_members uuid[])
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor(); member_id uuid; normalized text:=btrim(coalesce(p_name,'')); v_description text:=btrim(coalesce(p_description,'')); target uuid[];
BEGIN
 IF actor IS NULL OR NOT private.chat_can_create_group() THEN RAISE EXCEPTION 'Group creation unavailable' USING ERRCODE='42501'; END IF;
 IF p_id IS NULL OR length(normalized)<2 OR length(normalized)>80 OR length(v_description)>500 OR coalesce(cardinality(p_members),0)>50 THEN RAISE EXCEPTION 'Invalid group details'; END IF;
 SELECT coalesce(array_agg(DISTINCT m),'{}'::uuid[]) INTO target FROM unnest(coalesce(p_members,'{}'::uuid[])) m WHERE m IS NOT NULL AND m<>actor;
 -- Stable client-proposed ID allows idempotent retry of a committed creation.
 IF EXISTS(SELECT 1 FROM public.chat_groups WHERE id=p_id) THEN
  IF EXISTS(SELECT 1 FROM public.chat_groups WHERE id=p_id AND created_by=actor AND name=normalized AND coalesce(chat_groups.description,'')=v_description)
    AND private.chat_group_admin(p_id) THEN RETURN p_id; END IF;
  RAISE EXCEPTION 'Group identifier already used';
 END IF;
 FOREACH member_id IN ARRAY target LOOP
  IF NOT private.chat_contact_allowed(member_id) OR NOT EXISTS(SELECT 1 FROM public.profiles WHERE id=member_id) THEN RAISE EXCEPTION 'Member unavailable' USING ERRCODE='42501'; END IF;
 END LOOP;
 INSERT INTO public.chat_groups(id,name,description,created_by) VALUES(p_id,normalized,v_description,actor);
 INSERT INTO public.chat_group_members(group_id,user_id,role) VALUES(p_id,actor,'admin');
 INSERT INTO public.chat_group_members(group_id,user_id,role) SELECT p_id,m,'member' FROM unnest(target) m;
 RETURN p_id;
END;$$;
REVOKE ALL ON FUNCTION public.create_chat_group(uuid,text,text,uuid[]) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.create_chat_group(uuid,text,text,uuid[]) TO authenticated;

-- All live direct conversation creation clients switch to the RPC. Raw
-- membership INSERT/UPDATE/DELETE would allow joining someone else's thread.
CREATE OR REPLACE FUNCTION public.get_or_create_direct_conversation(p_other_user uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor(); conv uuid;
BEGIN
 IF actor IS NULL OR p_other_user IS NULL OR p_other_user=actor OR NOT EXISTS(SELECT 1 FROM public.profiles WHERE id=p_other_user) THEN RAISE EXCEPTION 'Invalid direct conversation' USING ERRCODE='42501'; END IF;
 IF EXISTS(SELECT 1 FROM public.blocked_users WHERE (user_id=actor AND blocked_user_id=p_other_user) OR (user_id=p_other_user AND blocked_user_id=actor)) THEN RAISE EXCEPTION 'Conversation unavailable' USING ERRCODE='42501'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(least(actor::text,p_other_user::text)||':'||greatest(actor::text,p_other_user::text),0));
 SELECT a.conversation_id INTO conv FROM public.conversation_participants a
 JOIN public.conversation_participants b ON a.conversation_id=b.conversation_id AND b.user_id=p_other_user
 WHERE a.user_id=actor AND (SELECT count(*) FROM public.conversation_participants c WHERE c.conversation_id=a.conversation_id)=2
 ORDER BY a.joined_at,a.conversation_id LIMIT 1;
 IF conv IS NOT NULL THEN RETURN conv; END IF;
 IF NOT private.chat_can_send(false) THEN RAISE EXCEPTION 'Messaging unavailable' USING ERRCODE='42501'; END IF;
 INSERT INTO public.conversations DEFAULT VALUES RETURNING id INTO conv;
 INSERT INTO public.conversation_participants(conversation_id,user_id) VALUES(conv,actor),(conv,p_other_user);
 RETURN conv;
END;$$;
REVOKE ALL ON FUNCTION public.get_or_create_direct_conversation(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.get_or_create_direct_conversation(uuid) TO authenticated;
REVOKE INSERT,DELETE ON public.conversations FROM PUBLIC,anon,authenticated;
REVOKE INSERT,UPDATE,DELETE ON public.conversation_participants FROM PUBLIC,anon,authenticated;
GRANT UPDATE(last_read_at) ON public.conversation_participants TO authenticated;

CREATE TABLE IF NOT EXISTS public.chat_group_messages(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), group_id uuid NOT NULL REFERENCES public.chat_groups(id) ON DELETE CASCADE,
 sender_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE, content text, media_url text, media_type text,
 reply_to_id uuid REFERENCES public.chat_group_messages(id) ON DELETE SET NULL,
 created_at timestamptz NOT NULL DEFAULT now(), is_deleted boolean NOT NULL DEFAULT false,
 edited_at timestamptz, message_type text NOT NULL DEFAULT 'text'
 CHECK(message_type='text'), CHECK(media_type IS NULL OR media_type IN ('image','video','audio','file')),
 CHECK(content IS NULL OR (length(content)<=50000 AND content ~ '^enc:v1:[A-Za-z0-9+/]+={0,2}$')),
 CHECK(is_deleted OR content IS NOT NULL OR media_url IS NOT NULL),
 CHECK((media_url IS NULL)=(media_type IS NULL))
);
CREATE INDEX IF NOT EXISTS chat_group_messages_history_idx ON public.chat_group_messages(group_id,created_at DESC,id DESC);
CREATE TABLE IF NOT EXISTS public.chat_group_message_reactions(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), message_id uuid NOT NULL REFERENCES public.chat_group_messages(id) ON DELETE CASCADE,
 user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,reaction text NOT NULL CHECK(reaction IN ('❤️','😂','😮','😢','👍','🔥')),
 created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(message_id,user_id)
);
ALTER TABLE public.chat_group_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_group_message_reactions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.chat_group_messages,public.chat_group_message_reactions FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT ON public.chat_group_messages TO authenticated;
GRANT SELECT ON public.chat_group_message_reactions TO authenticated;
GRANT ALL ON public.chat_group_messages,public.chat_group_message_reactions TO service_role;
CREATE POLICY "Group message read" ON public.chat_group_messages FOR SELECT TO authenticated USING(private.chat_group_member(group_id));
CREATE POLICY "Group message send" ON public.chat_group_messages FOR INSERT TO authenticated WITH CHECK(sender_id=private.chat_actor() AND private.chat_group_member(group_id) AND private.chat_can_send(true) AND NOT is_deleted AND edited_at IS NULL);
CREATE POLICY "Group reactions read" ON public.chat_group_message_reactions FOR SELECT TO authenticated USING(EXISTS(SELECT 1 FROM public.chat_group_messages m WHERE m.id=message_id AND private.chat_group_member(m.group_id)));

-- Private storage object names are canonical; an unpublished object is visible
-- only to its current authorized uploader. Other members need a matching saved message.
CREATE OR REPLACE FUNCTION private.chat_media_path_valid(p_name text)
RETURNS boolean LANGUAGE sql IMMUTABLE SET search_path='' AS $$
 SELECT p_name ~ '^(direct|group)/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[A-Za-z0-9][A-Za-z0-9._-]{0,119}$'
$$;
CREATE OR REPLACE FUNCTION private.chat_media_member(p_name text)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE thread uuid; actor uuid:=private.chat_actor();
BEGIN
 IF actor IS NULL OR NOT private.chat_media_path_valid(p_name) THEN RETURN false; END IF;
 thread:=split_part(p_name,'/',2)::uuid;
 IF split_part(p_name,'/',1)='direct' THEN
  RETURN public.is_conversation_participant(thread,actor) AND (SELECT count(*) FROM public.conversation_participants WHERE conversation_id=thread)=2;
 END IF;
 RETURN private.chat_group_member(thread);
END;$$;
CREATE OR REPLACE FUNCTION private.chat_media_saved(p_name text)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE thread uuid; sender uuid; msg uuid; ref text:='chat-media://'||p_name;
BEGIN
 IF NOT private.chat_media_path_valid(p_name) THEN RETURN false; END IF;
 thread:=split_part(p_name,'/',2)::uuid;sender:=split_part(p_name,'/',3)::uuid;msg:=split_part(p_name,'/',4)::uuid;
 IF split_part(p_name,'/',1)='direct' THEN
  RETURN EXISTS(SELECT 1 FROM public.messages WHERE id=msg AND conversation_id=thread AND sender_id=sender AND media_url=ref AND NOT COALESCE(is_deleted,false));
 END IF;
 RETURN EXISTS(SELECT 1 FROM public.chat_group_messages WHERE id=msg AND group_id=thread AND sender_id=sender AND media_url=ref AND NOT is_deleted);
END;$$;
CREATE OR REPLACE FUNCTION private.chat_media_owner(p_name text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_media_member(p_name) AND split_part(p_name,'/',3)=private.chat_actor()::text
$$;
CREATE OR REPLACE FUNCTION private.chat_media_read(p_name text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_media_member(p_name) AND (private.chat_media_owner(p_name) OR private.chat_media_saved(p_name))
$$;
CREATE OR REPLACE FUNCTION private.chat_media_upload(p_name text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_media_owner(p_name) AND private.chat_can_send(split_part(p_name,'/',1)='group') AND NOT private.chat_media_saved(p_name)
$$;
CREATE OR REPLACE FUNCTION private.chat_media_delete(p_name text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.chat_media_owner(p_name) AND NOT private.chat_media_saved(p_name)
$$;
REVOKE ALL ON FUNCTION private.chat_media_path_valid(text),private.chat_media_member(text),private.chat_media_saved(text),private.chat_media_owner(text),private.chat_media_read(text),private.chat_media_upload(text),private.chat_media_delete(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.chat_media_read(text),private.chat_media_upload(text),private.chat_media_delete(text) TO authenticated,anon;
INSERT INTO storage.buckets(id,name,public,file_size_limit) VALUES('chat-media','chat-media',false,20971520) ON CONFLICT(id) DO UPDATE SET public=false,file_size_limit=20971520;
CREATE POLICY "Chat private read" ON storage.objects FOR SELECT TO authenticated USING(bucket_id='chat-media' AND private.chat_media_read(name));
CREATE POLICY "Chat private read guard" ON storage.objects AS RESTRICTIVE FOR SELECT TO PUBLIC USING(bucket_id<>'chat-media' OR private.chat_media_read(name));
CREATE POLICY "Chat private upload" ON storage.objects FOR INSERT TO authenticated WITH CHECK(bucket_id='chat-media' AND private.chat_media_upload(name));
CREATE POLICY "Chat private upload guard" ON storage.objects AS RESTRICTIVE FOR INSERT TO PUBLIC WITH CHECK(bucket_id<>'chat-media' OR private.chat_media_upload(name));
CREATE POLICY "Chat private delete" ON storage.objects FOR DELETE TO authenticated USING(bucket_id='chat-media' AND private.chat_media_delete(name));
CREATE POLICY "Chat private delete guard" ON storage.objects AS RESTRICTIVE FOR DELETE TO PUBLIC USING(bucket_id<>'chat-media' OR private.chat_media_delete(name));
CREATE POLICY "Chat private immutable" ON storage.objects AS RESTRICTIVE FOR UPDATE TO PUBLIC USING(bucket_id<>'chat-media') WITH CHECK(bucket_id<>'chat-media');

-- Bind a new private reference to the actual thread, author, message UUID and
-- a concrete uploaded object. Reply targets must belong to the same thread.
CREATE OR REPLACE FUNCTION private.guard_chat_message()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor(); thread uuid; kind text; object_name text;
BEGIN
 IF TG_TABLE_NAME='chat_group_messages' THEN thread:=NEW.group_id;kind:='group'; ELSE thread:=NEW.conversation_id;kind:='direct'; END IF;
 IF actor IS NULL AND auth.uid() IS NOT NULL THEN RAISE EXCEPTION 'Anonymous chat unavailable' USING ERRCODE='42501'; END IF;
 IF TG_OP='INSERT' OR NEW.reply_to_id IS DISTINCT FROM OLD.reply_to_id THEN
  IF NEW.reply_to_id IS NOT NULL THEN
   IF kind='direct' THEN
    IF NOT EXISTS(SELECT 1 FROM public.messages WHERE id=NEW.reply_to_id AND conversation_id=thread) THEN RAISE EXCEPTION 'Invalid reply target'; END IF;
   ELSE
    IF NOT EXISTS(SELECT 1 FROM public.chat_group_messages WHERE id=NEW.reply_to_id AND group_id=thread) THEN RAISE EXCEPTION 'Invalid reply target'; END IF;
   END IF;
  END IF;
 END IF;
 IF NEW.media_url IS NOT NULL AND (kind='group' OR NEW.media_url LIKE 'chat-media://%') AND (TG_OP='INSERT' OR NEW.media_url IS DISTINCT FROM OLD.media_url) THEN
  IF NEW.media_url NOT LIKE 'chat-media://%' THEN RAISE EXCEPTION 'Group attachments require private storage'; END IF;
  object_name:=substr(NEW.media_url,length('chat-media://')+1);
  IF NOT private.chat_media_path_valid(object_name) OR split_part(object_name,'/',1)<>kind OR split_part(object_name,'/',2)<>thread::text
     OR split_part(object_name,'/',3)<>NEW.sender_id::text OR split_part(object_name,'/',4)<>NEW.id::text
     OR NOT EXISTS(SELECT 1 FROM storage.objects WHERE bucket_id='chat-media' AND name=object_name)
  THEN RAISE EXCEPTION 'Invalid private attachment reference' USING ERRCODE='42501'; END IF;
 END IF;
 IF kind='direct' AND TG_OP='INSERT' AND actor IS NOT NULL AND EXISTS(
  SELECT 1 FROM public.conversation_participants p JOIN public.blocked_users b
  ON (b.user_id=actor AND b.blocked_user_id=p.user_id) OR (b.blocked_user_id=actor AND b.user_id=p.user_id)
  WHERE p.conversation_id=thread AND p.user_id<>actor
 ) THEN RAISE EXCEPTION 'Conversation unavailable' USING ERRCODE='42501'; END IF;
 IF kind='direct' AND TG_OP='UPDATE' AND actor IS NOT NULL THEN
  IF NEW.id IS DISTINCT FROM OLD.id OR NEW.conversation_id IS DISTINCT FROM OLD.conversation_id OR NEW.sender_id IS DISTINCT FROM OLD.sender_id OR NEW.created_at IS DISTINCT FROM OLD.created_at
  THEN RAISE EXCEPTION 'Message identity immutable' USING ERRCODE='42501'; END IF;
  IF actor<>OLD.sender_id AND ((to_jsonb(NEW)-'is_read'-'is_pinned') IS DISTINCT FROM (to_jsonb(OLD)-'is_read'-'is_pinned')) THEN RAISE EXCEPTION 'Only the sender may edit this message' USING ERRCODE='42501'; END IF;
  IF actor=OLD.sender_id AND NEW.is_read IS DISTINCT FROM OLD.is_read THEN RAISE EXCEPTION 'Read receipt belongs to recipient' USING ERRCODE='42501'; END IF;
 END IF;
 RETURN NEW;
END;$$;
REVOKE ALL ON FUNCTION private.guard_chat_message() FROM PUBLIC,anon,authenticated;
CREATE TRIGGER guard_private_direct_chat BEFORE INSERT OR UPDATE ON public.messages FOR EACH ROW EXECUTE FUNCTION private.guard_chat_message();
CREATE TRIGGER guard_private_group_chat BEFORE INSERT OR UPDATE ON public.chat_group_messages FOR EACH ROW EXECUTE FUNCTION private.guard_chat_message();
CREATE OR REPLACE FUNCTION private.touch_group_chat()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE recipient uuid;
BEGIN
 UPDATE public.chat_groups SET updated_at=now() WHERE id=NEW.group_id;
 FOR recipient IN SELECT user_id FROM public.chat_group_members WHERE group_id=NEW.group_id AND user_id<>NEW.sender_id LOOP
  IF NOT EXISTS(SELECT 1 FROM public.blocked_users WHERE (user_id=recipient AND blocked_user_id=NEW.sender_id) OR (user_id=NEW.sender_id AND blocked_user_id=recipient)) THEN
   PERFORM public.create_notification(recipient,NEW.sender_id,'message','Group message','New group message','/groups/'||NEW.group_id::text);
  END IF;
 END LOOP;
 RETURN NEW;
END;$$;
REVOKE ALL ON FUNCTION private.touch_group_chat() FROM PUBLIC,anon,authenticated;
CREATE TRIGGER touch_group_chat_after_message AFTER INSERT ON public.chat_group_messages FOR EACH ROW EXECUTE FUNCTION private.touch_group_chat();

-- Direct reaction insert requires actual message membership, not just own user_id.
CREATE POLICY "Direct reaction membership guard" ON public.message_reactions AS RESTRICTIVE FOR INSERT TO PUBLIC WITH CHECK(EXISTS(SELECT 1 FROM public.messages m WHERE m.id=message_id AND public.is_conversation_participant(m.conversation_id,private.chat_actor())) AND private.chat_can_send(false));
CREATE OR REPLACE FUNCTION public.toggle_chat_reaction(p_message uuid,p_group boolean,p_reaction text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=private.chat_actor(); already boolean;
BEGIN
 IF actor IS NULL OR p_reaction NOT IN ('❤️','😂','😮','😢','👍','🔥') OR NOT private.chat_can_send(p_group) THEN RAISE EXCEPTION 'Reaction unavailable' USING ERRCODE='42501'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(actor::text||':'||p_message::text,0));
 IF p_group THEN
  IF NOT EXISTS(SELECT 1 FROM public.chat_group_messages WHERE id=p_message AND NOT is_deleted AND private.chat_group_member(group_id)) THEN RAISE EXCEPTION 'Message unavailable' USING ERRCODE='42501'; END IF;
  SELECT EXISTS(SELECT 1 FROM public.chat_group_message_reactions WHERE message_id=p_message AND user_id=actor AND reaction=p_reaction) INTO already;
  DELETE FROM public.chat_group_message_reactions WHERE message_id=p_message AND user_id=actor;
  IF NOT already THEN INSERT INTO public.chat_group_message_reactions(message_id,user_id,reaction) VALUES(p_message,actor,p_reaction); END IF;
 ELSE
  IF NOT EXISTS(SELECT 1 FROM public.messages WHERE id=p_message AND NOT COALESCE(is_deleted,false) AND public.is_conversation_participant(conversation_id,actor)) THEN RAISE EXCEPTION 'Message unavailable' USING ERRCODE='42501'; END IF;
  SELECT EXISTS(SELECT 1 FROM public.message_reactions WHERE message_id=p_message AND user_id=actor AND reaction=p_reaction) INTO already;
  DELETE FROM public.message_reactions WHERE message_id=p_message AND user_id=actor;
  IF NOT already THEN INSERT INTO public.message_reactions(message_id,user_id,reaction) VALUES(p_message,actor,p_reaction); END IF;
 END IF;
END;$$;
REVOKE ALL ON FUNCTION public.toggle_chat_reaction(uuid,boolean,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.toggle_chat_reaction(uuid,boolean,text) TO authenticated;
