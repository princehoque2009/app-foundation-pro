-- Close Friends: a private, directional allowlist for new audience-limited content.
-- Existing private-looking stories with public object URLs are owner-only; they
-- cannot be declared private retroactively without moving the original asset.
BEGIN;
CREATE SCHEMA IF NOT EXISTS private;
GRANT USAGE ON SCHEMA private TO authenticated;
CREATE TABLE IF NOT EXISTS public.close_friends (
  owner_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  friend_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (owner_id, friend_id),
  CHECK (owner_id <> friend_id)
);
ALTER TABLE public.close_friends ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.close_friends FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, DELETE ON public.close_friends TO authenticated;
GRANT ALL ON public.close_friends TO service_role;

-- Only existing directional follows can be selected; blocked people cannot
-- remain eligible, even if a membership row is retained.
CREATE OR REPLACE FUNCTION private.close_friend_eligible(p_owner uuid, p_friend uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT p_owner = auth.uid() AND p_owner <> p_friend
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND EXISTS (SELECT 1 FROM public.friendships f WHERE f.user_id=p_owner AND f.friend_id=p_friend)
    AND NOT EXISTS (SELECT 1 FROM public.blocked_users b
      WHERE (b.user_id=p_owner AND b.blocked_user_id=p_friend)
         OR (b.user_id=p_friend AND b.blocked_user_id=p_owner));
$$;
CREATE OR REPLACE FUNCTION private.is_close_friend(p_owner uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND EXISTS (SELECT 1 FROM public.close_friends c
      WHERE c.owner_id=p_owner AND c.friend_id=auth.uid())
    AND EXISTS (SELECT 1 FROM public.friendships f
      WHERE f.user_id=p_owner AND f.friend_id=auth.uid())
    AND NOT EXISTS (SELECT 1 FROM public.blocked_users b
      WHERE (b.user_id=p_owner AND b.blocked_user_id=auth.uid())
         OR (b.user_id=auth.uid() AND b.blocked_user_id=p_owner));
$$;
REVOKE ALL ON FUNCTION private.close_friend_eligible(uuid,uuid), private.is_close_friend(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.close_friend_eligible(uuid,uuid), private.is_close_friend(uuid) TO authenticated;
DROP POLICY IF EXISTS "Close friends list owner reads" ON public.close_friends;
CREATE POLICY "Close friends list owner reads" ON public.close_friends FOR SELECT TO authenticated
  USING (owner_id=auth.uid() AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false));
DROP POLICY IF EXISTS "Close friends list owner adds" ON public.close_friends;
CREATE POLICY "Close friends list owner adds" ON public.close_friends FOR INSERT TO authenticated
  WITH CHECK (private.close_friend_eligible(owner_id,friend_id));
DROP POLICY IF EXISTS "Close friends list owner removes" ON public.close_friends;
CREATE POLICY "Close friends list owner removes" ON public.close_friends FOR DELETE TO authenticated
  USING (owner_id=auth.uid() AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false));

-- Restricted rows never bypass authorization through older permissive policies.
CREATE OR REPLACE FUNCTION private.close_post_allowed(p_post_id uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT EXISTS (SELECT 1 FROM public.posts p WHERE p.id=p_post_id AND
    (p.visibility IS DISTINCT FROM 'close_friends' OR
     (auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
      AND (p.user_id=auth.uid() OR private.is_close_friend(p.user_id)))));
$$;
CREATE OR REPLACE FUNCTION private.close_story_allowed(p_story_id uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT EXISTS (SELECT 1 FROM public.stories s WHERE s.id=p_story_id AND
    (s.visibility IS DISTINCT FROM convert_to('close_friends','UTF8') OR
      (auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) AND
       (s.user_id=auth.uid() OR (s.expires_at>now() AND NOT s.is_archived
         AND s.media_url LIKE 'close-friends-media/' || s.user_id::text || '/story/' || s.id::text || '/%'
         AND private.is_close_friend(s.user_id))))));
$$;
CREATE OR REPLACE FUNCTION private.close_note_allowed(p_note_id uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT EXISTS (SELECT 1 FROM public.user_notes n WHERE n.id=p_note_id AND
    (n.audience IS DISTINCT FROM 'close_friends' OR (auth.uid() IS NOT NULL
      AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) AND
      (n.user_id=auth.uid() OR (n.expires_at>now() AND private.is_close_friend(n.user_id))))));
$$;
REVOKE ALL ON FUNCTION private.close_post_allowed(uuid),private.close_story_allowed(uuid),private.close_note_allowed(uuid) FROM PUBLIC;
-- Anonymous role needs execution only for restrictive guards on legacy public policies; functions reveal no private content.
GRANT EXECUTE ON FUNCTION private.close_post_allowed(uuid),private.close_story_allowed(uuid),private.close_note_allowed(uuid) TO authenticated, anon;
GRANT USAGE ON SCHEMA private TO anon;

DROP POLICY IF EXISTS "Close friends post privacy guard" ON public.posts;
CREATE POLICY "Close friends post privacy guard" ON public.posts AS RESTRICTIVE FOR SELECT TO PUBLIC
  USING (private.close_post_allowed(id));
DROP POLICY IF EXISTS "Close friends stories privacy guard" ON public.stories;
CREATE POLICY "Close friends stories privacy guard" ON public.stories AS RESTRICTIVE FOR SELECT TO PUBLIC
  USING (private.close_story_allowed(id));
DROP POLICY IF EXISTS "Close friends stories permitted" ON public.stories;
CREATE POLICY "Close friends stories permitted" ON public.stories FOR SELECT TO authenticated
  USING (visibility=convert_to('close_friends','UTF8') AND expires_at>now() AND private.close_story_allowed(id));
DROP POLICY IF EXISTS "Close friends notes privacy guard" ON public.user_notes;
CREATE POLICY "Close friends notes privacy guard" ON public.user_notes AS RESTRICTIVE FOR SELECT TO PUBLIC
  USING (private.close_note_allowed(id));
DROP POLICY IF EXISTS "Close friends notes permitted" ON public.user_notes;
CREATE POLICY "Close friends notes permitted" ON public.user_notes FOR SELECT TO authenticated
  USING (audience='close_friends' AND private.close_note_allowed(id));

-- Keep the existing public/circle activity semantics while ensuring even staff
-- and direct REST queries cannot bypass Close Friends membership.
CREATE OR REPLACE FUNCTION private.can_view_post_activity(p_post_id uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
    AND private.close_post_allowed(p_post_id)
    AND (
      public.has_role(auth.uid(),'admin'::public.app_role)
      OR public.has_role(auth.uid(),'moderator'::public.app_role)
      OR public.has_role(auth.uid(),'advisor'::public.app_role)
      OR public.has_role(auth.uid(),'COO'::public.app_role)
      OR EXISTS (
        SELECT 1 FROM public.posts p JOIN public.profiles author ON author.id=p.user_id
        WHERE p.id=p_post_id AND
          (p.is_archived=false OR (p.visibility='close_friends' AND p.user_id=auth.uid()))
          AND (p.user_id=auth.uid()
            OR (p.circle_id IS NULL AND p.visibility='public' AND
              (author.account_type='public' OR EXISTS (SELECT 1 FROM public.friendships f WHERE
                (f.user_id=auth.uid() AND f.friend_id=p.user_id) OR
                (f.friend_id=auth.uid() AND f.user_id=p.user_id))))
            OR (p.circle_id IS NULL AND p.visibility='close_friends' AND private.is_close_friend(p.user_id))
            OR (p.circle_id IS NOT NULL AND EXISTS (SELECT 1 FROM public.community_group_members m
              WHERE m.group_id=p.circle_id AND m.user_id=auth.uid())))
      )
    );
$$;
REVOKE ALL ON FUNCTION private.can_view_post_activity(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.can_view_post_activity(uuid) TO authenticated;

-- Dependents must not disclose private content or allow guessed IDs to create
-- activity, even if their older policies only checked the acting user.
DO $$ DECLARE t text; BEGIN
  FOREACH t IN ARRAY ARRAY['post_media','comments','likes','post_reactions','post_views','saved_posts','pinned_posts'] LOOP
    IF to_regclass(format('public.%I',t)) IS NOT NULL THEN
      EXECUTE format('DROP POLICY IF EXISTS "Close friends post dependency guard" ON public.%I',t);
      EXECUTE format('CREATE POLICY "Close friends post dependency guard" ON public.%I AS RESTRICTIVE FOR ALL TO PUBLIC USING (private.close_post_allowed(post_id)) WITH CHECK (private.close_post_allowed(post_id))',t);
    END IF;
  END LOOP;
  FOREACH t IN ARRAY ARRAY['story_views','story_reactions','story_stickers','story_highlight_items'] LOOP
    IF to_regclass(format('public.%I',t)) IS NOT NULL THEN
      EXECUTE format('DROP POLICY IF EXISTS "Close friends story dependency guard" ON public.%I',t);
      EXECUTE format('CREATE POLICY "Close friends story dependency guard" ON public.%I AS RESTRICTIVE FOR ALL TO PUBLIC USING (private.close_story_allowed(story_id)) WITH CHECK (private.close_story_allowed(story_id))',t);
    END IF;
  END LOOP;
END $$;

CREATE OR REPLACE FUNCTION private.close_comment_allowed(p_comment uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT EXISTS (SELECT 1 FROM public.comments c WHERE c.id=p_comment AND private.close_post_allowed(c.post_id));
$$;
CREATE OR REPLACE FUNCTION private.close_sticker_allowed(p_sticker uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT EXISTS (SELECT 1 FROM public.story_stickers s WHERE s.id=p_sticker AND private.close_story_allowed(s.story_id));
$$;
REVOKE ALL ON FUNCTION private.close_comment_allowed(uuid),private.close_sticker_allowed(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.close_comment_allowed(uuid),private.close_sticker_allowed(uuid) TO authenticated,anon;
DROP POLICY IF EXISTS "Close friends comment dependency guard" ON public.comment_reactions;
CREATE POLICY "Close friends comment dependency guard" ON public.comment_reactions AS RESTRICTIVE FOR ALL TO PUBLIC
 USING (private.close_comment_allowed(comment_id)) WITH CHECK (private.close_comment_allowed(comment_id));
DROP POLICY IF EXISTS "Close friends note dependency guard" ON public.note_reactions;
CREATE POLICY "Close friends note dependency guard" ON public.note_reactions AS RESTRICTIVE FOR ALL TO PUBLIC
 USING (private.close_note_allowed(note_id)) WITH CHECK (private.close_note_allowed(note_id));
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['story_poll_votes','story_question_responses'] LOOP
  IF to_regclass(format('public.%I',t)) IS NOT NULL THEN
   EXECUTE format('DROP POLICY IF EXISTS "Close friends sticker dependency guard" ON public.%I',t);
   EXECUTE format('CREATE POLICY "Close friends sticker dependency guard" ON public.%I AS RESTRICTIVE FOR ALL TO PUBLIC USING (private.close_sticker_allowed(sticker_id)) WITH CHECK (private.close_sticker_allowed(sticker_id))', t);
  END IF;
 END LOOP;
END $$;

-- The private bucket is separate from the public legacy buckets. Only owners
-- can upload/delete in their path; eligible viewers can sign concrete objects
-- referenced by a corresponding close-friends post or active story.
INSERT INTO storage.buckets (id,name,public) VALUES ('close-friends-media','close-friends-media',false)
  ON CONFLICT(id) DO UPDATE SET public=false;
CREATE OR REPLACE FUNCTION private.close_media_owner(p_name text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
   AND split_part(p_name,'/',1)=auth.uid()::text
   AND split_part(p_name,'/',2) IN ('post','story')
   AND split_part(p_name,'/',3) ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
   AND split_part(p_name,'/',4) ~ '^[A-Za-z0-9._-]+$'
   AND split_part(p_name,'/',5)='';
$$;
CREATE OR REPLACE FUNCTION private.close_media_read(p_name text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT private.close_media_owner(p_name) OR
   (auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) AND (
     EXISTS (SELECT 1 FROM public.posts p WHERE p.visibility='close_friends' AND NOT p.is_archived
       AND p.user_id::text=split_part(p_name,'/',1) AND split_part(p_name,'/',2)='post'
       AND p.id::text=split_part(p_name,'/',3) AND private.is_close_friend(p.user_id)
       AND (p.media_url='close-friends-media/'||p_name OR EXISTS
         (SELECT 1 FROM public.post_media m WHERE m.post_id=p.id AND m.media_url='close-friends-media/'||p_name)))
     OR EXISTS (SELECT 1 FROM public.stories s WHERE s.visibility=convert_to('close_friends','UTF8')
       AND s.user_id::text=split_part(p_name,'/',1) AND split_part(p_name,'/',2)='story'
       AND s.id::text=split_part(p_name,'/',3) AND NOT s.is_archived AND s.expires_at>now()
       AND s.media_url='close-friends-media/'||p_name AND private.is_close_friend(s.user_id))
   ));
$$;
REVOKE ALL ON FUNCTION private.close_media_owner(text),private.close_media_read(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION private.close_media_owner(text),private.close_media_read(text) TO authenticated,anon;
DROP POLICY IF EXISTS "Private close media read" ON storage.objects;
CREATE POLICY "Private close media read" ON storage.objects FOR SELECT TO authenticated
 USING (bucket_id='close-friends-media' AND private.close_media_read(name));
DROP POLICY IF EXISTS "Private close media read guard" ON storage.objects;
CREATE POLICY "Private close media read guard" ON storage.objects AS RESTRICTIVE FOR SELECT TO PUBLIC
 USING (bucket_id<>'close-friends-media' OR private.close_media_read(name));
DROP POLICY IF EXISTS "Private close media upload" ON storage.objects;
CREATE POLICY "Private close media upload" ON storage.objects FOR INSERT TO authenticated
 WITH CHECK (bucket_id='close-friends-media' AND private.close_media_owner(name));
DROP POLICY IF EXISTS "Private close media upload guard" ON storage.objects;
CREATE POLICY "Private close media upload guard" ON storage.objects AS RESTRICTIVE FOR INSERT TO PUBLIC
 WITH CHECK (bucket_id<>'close-friends-media' OR private.close_media_owner(name));
DROP POLICY IF EXISTS "Private close media delete" ON storage.objects;
CREATE POLICY "Private close media delete" ON storage.objects FOR DELETE TO authenticated
 USING (bucket_id='close-friends-media' AND private.close_media_owner(name));
DROP POLICY IF EXISTS "Private close media delete guard" ON storage.objects;
CREATE POLICY "Private close media delete guard" ON storage.objects AS RESTRICTIVE FOR DELETE TO PUBLIC
 USING (bucket_id<>'close-friends-media' OR private.close_media_owner(name));
DROP POLICY IF EXISTS "Private close media immutable" ON storage.objects;
CREATE POLICY "Private close media immutable" ON storage.objects AS RESTRICTIVE FOR UPDATE TO PUBLIC
 USING (bucket_id<>'close-friends-media') WITH CHECK (bucket_id<>'close-friends-media');

-- Fail closed: restricted posts/stories may contain only their own private
-- marker, and previously public media cannot be made private by changing a flag.
CREATE OR REPLACE FUNCTION private.guard_close_post_media()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF TG_OP='UPDATE' AND NEW.visibility IS DISTINCT FROM OLD.visibility AND
     (NEW.visibility='close_friends' OR OLD.visibility='close_friends') THEN
   RAISE EXCEPTION 'A Close Friends post audience cannot be changed after sharing' USING ERRCODE='23514';
 END IF;
 IF NEW.visibility='close_friends' AND (NEW.circle_id IS NOT NULL OR
     (NEW.media_url IS NOT NULL AND NEW.media_url NOT LIKE 'close-friends-media/'||NEW.user_id::text||'/post/'||NEW.id::text||'/%')) THEN
   RAISE EXCEPTION 'Close Friends posts require private media' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS guard_close_post_media ON public.posts;
CREATE TRIGGER guard_close_post_media BEFORE INSERT OR UPDATE OF visibility,media_url,user_id,id,is_reel,circle_id ON public.posts FOR EACH ROW EXECUTE FUNCTION private.guard_close_post_media();
CREATE OR REPLACE FUNCTION private.guard_close_post_media_item()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE p public.posts%ROWTYPE;
BEGIN
 SELECT * INTO p FROM public.posts WHERE id=NEW.post_id;
 IF p.visibility='close_friends' AND NEW.media_url NOT LIKE 'close-friends-media/'||p.user_id::text||'/post/'||p.id::text||'/%' THEN
   RAISE EXCEPTION 'Close Friends posts require private media' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS guard_close_post_media_item ON public.post_media;
CREATE TRIGGER guard_close_post_media_item BEFORE INSERT OR UPDATE OF media_url,post_id ON public.post_media FOR EACH ROW EXECUTE FUNCTION private.guard_close_post_media_item();
CREATE OR REPLACE FUNCTION private.guard_close_story_media()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF TG_OP='UPDATE' AND NEW.visibility IS DISTINCT FROM OLD.visibility AND
    (NEW.visibility=convert_to('close_friends','UTF8') OR OLD.visibility=convert_to('close_friends','UTF8')) THEN
   RAISE EXCEPTION 'A Close Friends story audience cannot be changed after sharing' USING ERRCODE='23514';
 END IF;
 IF NEW.visibility=convert_to('close_friends','UTF8') AND
    NEW.media_url NOT LIKE 'close-friends-media/'||NEW.user_id::text||'/story/'||NEW.id::text||'/%' THEN
   RAISE EXCEPTION 'Close Friends stories require private media' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS guard_close_story_media ON public.stories;
CREATE TRIGGER guard_close_story_media BEFORE INSERT OR UPDATE OF visibility,media_url,user_id,id ON public.stories FOR EACH ROW EXECUTE FUNCTION private.guard_close_story_media();
REVOKE ALL ON FUNCTION private.guard_close_post_media(),private.guard_close_post_media_item(),private.guard_close_story_media() FROM PUBLIC,anon,authenticated;
-- SECURITY DEFINER activity RPC must not let a guessed restricted story ID
-- create observable changes. Only a recorded, authorized viewer can refresh count.
CREATE OR REPLACE FUNCTION public.increment_story_views(p_story_id uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF auth.uid() IS NULL OR NOT private.close_story_allowed(p_story_id) OR NOT EXISTS (
   SELECT 1 FROM public.story_views sv WHERE sv.story_id=p_story_id AND sv.viewer_id=auth.uid()
 ) THEN RETURN; END IF;
 UPDATE public.stories SET views_count=(SELECT count(*) FROM public.story_views WHERE story_id=p_story_id)
 WHERE id=p_story_id;
END $$;
REVOKE EXECUTE ON FUNCTION public.increment_story_views(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.increment_story_views(uuid) TO authenticated;

-- Mentions or replies must not notify somebody outside a restricted audience.
-- Applies to all notification producers without replacing the existing push/trigger system.
CREATE OR REPLACE FUNCTION private.guard_close_post_notification()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE target_id uuid; p public.posts%ROWTYPE;
BEGIN
 IF NEW.action_url IS NULL OR NEW.action_url !~ '^/post/[0-9a-fA-F-]{36}($|[?#])' THEN RETURN NEW; END IF;
 BEGIN target_id := substring(NEW.action_url from '^/post/([0-9a-fA-F-]{36})')::uuid;
 EXCEPTION WHEN invalid_text_representation THEN RETURN NEW; END;
 SELECT * INTO p FROM public.posts WHERE id=target_id;
 IF FOUND AND p.visibility='close_friends' AND NEW.user_id<>p.user_id AND NOT EXISTS (
   SELECT 1 FROM public.close_friends c
   JOIN public.friendships f ON f.user_id=c.owner_id AND f.friend_id=c.friend_id
   WHERE c.owner_id=p.user_id AND c.friend_id=NEW.user_id
   AND NOT EXISTS (SELECT 1 FROM public.blocked_users b WHERE
     (b.user_id=c.owner_id AND b.blocked_user_id=c.friend_id) OR
     (b.user_id=c.friend_id AND b.blocked_user_id=c.owner_id))
 ) THEN RETURN NULL; END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS guard_close_post_notification ON public.notifications;
CREATE TRIGGER guard_close_post_notification BEFORE INSERT ON public.notifications FOR EACH ROW EXECUTE FUNCTION private.guard_close_post_notification();
REVOKE ALL ON FUNCTION private.guard_close_post_notification() FROM PUBLIC,anon,authenticated;
COMMIT;
