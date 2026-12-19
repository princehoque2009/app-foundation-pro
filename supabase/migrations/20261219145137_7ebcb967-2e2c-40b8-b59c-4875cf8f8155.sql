ALTER FUNCTION public.is_group_admin(uuid, uuid) SET search_path = '';
ALTER FUNCTION public.set_profiles_id() SET search_path = '';

CREATE OR REPLACE FUNCTION public.can_view_friendship_row(p_user_id uuid, p_friend_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
  SELECT auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND (
      auth.uid() = p_user_id
      OR auth.uid() = p_friend_id
      OR EXISTS (
        SELECT 1
        FROM public.profiles AS p
        WHERE p.id IN (p_user_id, p_friend_id)
          AND p.account_type = 'public'
      )
      OR EXISTS (
        SELECT 1
        FROM public.friendships AS f
        WHERE (f.user_id = auth.uid() AND f.friend_id IN (p_user_id, p_friend_id))
           OR (f.friend_id = auth.uid() AND f.user_id IN (p_user_id, p_friend_id))
      )
    );
$function$;
REVOKE ALL ON FUNCTION public.can_view_friendship_row(uuid, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_view_friendship_row(uuid, uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.can_view_group_member_rows(p_group_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
  SELECT auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND EXISTS (
      SELECT 1
      FROM public.community_groups AS g
      WHERE g.id = p_group_id
        AND (
          g.privacy = 'public'
          OR g.created_by = auth.uid()
          OR EXISTS (
            SELECT 1
            FROM public.community_group_members AS m
            WHERE m.group_id = g.id AND m.user_id = auth.uid()
          )
        )
    );
$function$;
REVOKE ALL ON FUNCTION public.can_view_group_member_rows(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_view_group_member_rows(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.can_view_page_member_rows(p_page_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
  SELECT auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND EXISTS (
      SELECT 1
      FROM public.pages AS p
      WHERE p.id = p_page_id
        AND (
          p.privacy = 'public'
          OR p.created_by = auth.uid()
          OR EXISTS (
            SELECT 1
            FROM public.page_members AS m
            WHERE m.page_id = p.id AND m.user_id = auth.uid()
          )
        )
    );
$function$;
REVOKE ALL ON FUNCTION public.can_view_page_member_rows(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_view_page_member_rows(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.is_page_owner(p_page_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
  SELECT auth.uid() IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.pages AS p
      WHERE p.id = p_page_id AND p.created_by = auth.uid()
    );
$function$;
REVOKE ALL ON FUNCTION public.is_page_owner(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.is_page_owner(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.can_view_post_activity(p_post_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
  SELECT auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND (
      public.has_role(auth.uid(), 'admin'::public.app_role)
      OR public.has_role(auth.uid(), 'moderator'::public.app_role)
      OR public.has_role(auth.uid(), 'advisor'::public.app_role)
      OR public.has_role(auth.uid(), 'COO'::public.app_role)
      OR EXISTS (
        SELECT 1
        FROM public.posts AS p
        JOIN public.profiles AS author ON author.id = p.user_id
        WHERE p.id = p_post_id
          AND p.is_archived = false
          AND (
            p.user_id = auth.uid()
            OR (
              p.visibility = 'public'
              AND (
                author.account_type = 'public'
                OR EXISTS (
                  SELECT 1 FROM public.friendships AS f
                  WHERE f.user_id = auth.uid() AND f.friend_id = p.user_id
                )
                OR EXISTS (
                  SELECT 1 FROM public.friendships AS f
                  WHERE f.friend_id = auth.uid() AND f.user_id = p.user_id
                )
              )
            )
            OR (
              p.circle_id IS NOT NULL
              AND EXISTS (
                SELECT 1 FROM public.community_group_members AS m
                WHERE m.group_id = p.circle_id AND m.user_id = auth.uid()
              )
            )
          )
      )
    );
$function$;
REVOKE ALL ON FUNCTION public.can_view_post_activity(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_view_post_activity(uuid) TO authenticated;

DROP POLICY IF EXISTS "System can insert ad analytics" ON public.ad_analytics;
CREATE POLICY "System can insert ad analytics"
  ON public.ad_analytics FOR INSERT TO authenticated
  WITH CHECK (
    auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND (user_id IS NULL OR user_id = auth.uid())
    AND event_type IN ('impression', 'click')
  );

DROP POLICY IF EXISTS "Anyone can read app settings" ON public.app_settings;
CREATE POLICY "Anyone can read app settings"
  ON public.app_settings FOR SELECT TO public
  USING (setting_key IN (
    'calls_enabled', 'explore_enabled', 'group_chats_enabled', 'maintenance_mode',
    'message_requests_enabled', 'messaging_enabled', 'min_age_required',
    'notifications_enabled', 'phone_login_enabled', 'posting_enabled',
    'profile_editing_enabled', 'require_dob', 'stories_enabled', 'voice_messages_enabled'
  ));

DROP POLICY IF EXISTS "Circle comments viewable by all" ON public.circle_post_comments;
CREATE POLICY "Circle comments viewable by group audience"
  ON public.circle_post_comments FOR SELECT TO authenticated
  USING (
    auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND EXISTS (
      SELECT 1 FROM public.community_group_posts AS p
      WHERE p.id = circle_post_comments.post_id
    )
  );

DROP POLICY IF EXISTS "Circle post likes viewable by all" ON public.circle_post_likes;
CREATE POLICY "Circle post likes viewable by group audience"
  ON public.circle_post_likes FOR SELECT TO authenticated
  USING (
    auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND EXISTS (
      SELECT 1 FROM public.community_group_posts AS p
      WHERE p.id = circle_post_likes.post_id
    )
  );

DROP POLICY IF EXISTS "Comment reactions are viewable by everyone" ON public.comment_reactions;
CREATE POLICY "Comment reactions viewable with their post"
  ON public.comment_reactions FOR SELECT TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.comments AS c
      WHERE c.id = comment_reactions.comment_id
        AND public.can_view_post_activity(c.post_id)
    )
  );

DROP POLICY IF EXISTS "Comments are viewable by everyone" ON public.comments;
CREATE POLICY "Comments viewable with their post"
  ON public.comments FOR SELECT TO authenticated
  USING (public.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Group members viewable" ON public.community_group_members;
CREATE POLICY "Group members viewable by group audience"
  ON public.community_group_members FOR SELECT TO authenticated
  USING (public.can_view_group_member_rows(group_id));

DROP POLICY IF EXISTS "Authenticated users can create conversations" ON public.conversations;
DROP POLICY IF EXISTS "Users can create conversations" ON public.conversations;

DROP POLICY IF EXISTS "Enable read access for all users" ON public.friendships;
CREATE POLICY "Friendships viewable by profile audience"
  ON public.friendships FOR SELECT TO authenticated
  USING (public.can_view_friendship_row(user_id, friend_id));

DROP POLICY IF EXISTS "Likes are viewable by everyone" ON public.likes;
CREATE POLICY "Likes viewable with their post"
  ON public.likes FOR SELECT TO authenticated
  USING (public.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Public can read permanent" ON public.nitro_permanent_unlocks;
DROP POLICY IF EXISTS "Public can read trials" ON public.nitro_trials;

DROP POLICY IF EXISTS "Authenticated users can view note reactions" ON public.note_reactions;
CREATE POLICY "Note reactions viewable with their note"
  ON public.note_reactions FOR SELECT TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.user_notes AS n
      WHERE n.id = note_reactions.note_id
        AND n.expires_at > now()
        AND (
          n.user_id = auth.uid()
          OR n.audience = 'everyone'
          OR (
            n.audience = 'followers'
            AND EXISTS (
              SELECT 1 FROM public.friendships AS f
              WHERE f.user_id = auth.uid() AND f.friend_id = n.user_id
            )
          )
        )
    )
  );

DROP POLICY IF EXISTS "System can create notifications" ON public.notifications;
CREATE POLICY "Authorized staff can create notifications"
  ON public.notifications FOR INSERT TO authenticated
  WITH CHECK (
    auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND (from_user_id IS NULL OR from_user_id = auth.uid())
    AND (
      public.has_role(auth.uid(), 'admin'::public.app_role)
      OR public.has_role(auth.uid(), 'moderator'::public.app_role)
      OR public.has_role(auth.uid(), 'advisor'::public.app_role)
      OR public.has_role(auth.uid(), 'support'::public.app_role)
      OR public.has_role(auth.uid(), 'COO'::public.app_role)
    )
  );

DROP POLICY IF EXISTS "Page members viewable" ON public.page_members;
CREATE POLICY "Page members viewable by page audience"
  ON public.page_members FOR SELECT TO authenticated
  USING (public.can_view_page_member_rows(page_id));

DROP POLICY IF EXISTS "Page admins can manage members" ON public.page_members;
CREATE POLICY "Page admins can manage members"
  ON public.page_members FOR ALL TO authenticated
  USING (public.is_page_owner(page_id))
  WITH CHECK (public.is_page_owner(page_id));

DROP POLICY IF EXISTS "Pinned posts are viewable by everyone" ON public.pinned_posts;
CREATE POLICY "Pinned posts viewable with their post"
  ON public.pinned_posts FOR SELECT TO authenticated
  USING (public.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Post media is viewable by everyone" ON public.post_media;
CREATE POLICY "Post media viewable with their post"
  ON public.post_media FOR SELECT TO authenticated
  USING (public.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "rankings readable" ON public.post_rankings;

DROP POLICY IF EXISTS "Reactions viewable by everyone" ON public.post_reactions;
CREATE POLICY "Reactions viewable with their post"
  ON public.post_reactions FOR SELECT TO authenticated
  USING (public.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Anyone authenticated can view user status" ON public.user_status;
CREATE POLICY "User status viewable by friends and chat members"
  ON public.user_status FOR SELECT TO authenticated
  USING (
    auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
    AND (
      user_id = auth.uid()
      OR EXISTS (
        SELECT 1 FROM public.friendships AS f
        WHERE (f.user_id = auth.uid() AND f.friend_id = user_status.user_id)
           OR (f.friend_id = auth.uid() AND f.user_id = user_status.user_id)
      )
      OR EXISTS (
        SELECT 1
        FROM public.conversation_participants AS cp
        WHERE cp.user_id = user_status.user_id
          AND public.is_conversation_participant(cp.conversation_id, auth.uid())
      )
    )
  );

DROP POLICY IF EXISTS "Signed-in members can browse the scrapbook" ON public.vault_shares;
CREATE POLICY "Full members can browse the scrapbook"
  ON public.vault_shares FOR SELECT TO authenticated
  USING (
    auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
  );

DROP POLICY IF EXISTS "Authenticated users can upload lab media" ON storage.objects;
CREATE POLICY "Authenticated users can upload lab media"
  ON storage.objects FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'lab-media'
    AND owner_id = (SELECT auth.uid()::text)
  );

DROP POLICY IF EXISTS "Authenticated users can upload to banners" ON storage.objects;
CREATE POLICY "Authenticated users can upload to banners"
  ON storage.objects FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'banners'
    AND owner_id = (SELECT auth.uid()::text)
  );

DROP POLICY IF EXISTS "Authenticated users can upload to avatars" ON storage.objects;
CREATE POLICY "Authenticated users can upload to avatars"
  ON storage.objects FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'avatars'
    AND owner_id = (SELECT auth.uid()::text)
  );

DROP POLICY IF EXISTS "Authenticated users can upload to post-media" ON storage.objects;
CREATE POLICY "Authenticated users can upload to post-media"
  ON storage.objects FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'post-media'
    AND owner_id = (SELECT auth.uid()::text)
  );