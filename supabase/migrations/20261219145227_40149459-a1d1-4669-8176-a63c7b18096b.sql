CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC;
GRANT USAGE ON SCHEMA private TO authenticated;

CREATE OR REPLACE FUNCTION private.can_view_friendship_row(p_user_id uuid, p_friend_id uuid)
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
REVOKE ALL ON FUNCTION private.can_view_friendship_row(uuid, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.can_view_friendship_row(uuid, uuid) TO authenticated;

CREATE OR REPLACE FUNCTION private.can_view_group_member_rows(p_group_id uuid)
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
REVOKE ALL ON FUNCTION private.can_view_group_member_rows(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.can_view_group_member_rows(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION private.can_view_page_member_rows(p_page_id uuid)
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
REVOKE ALL ON FUNCTION private.can_view_page_member_rows(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.can_view_page_member_rows(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION private.is_page_owner(p_page_id uuid)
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
REVOKE ALL ON FUNCTION private.is_page_owner(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_page_owner(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION private.can_view_post_activity(p_post_id uuid)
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
REVOKE ALL ON FUNCTION private.can_view_post_activity(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.can_view_post_activity(uuid) TO authenticated;

DROP POLICY IF EXISTS "Friendships viewable by profile audience" ON public.friendships;
CREATE POLICY "Friendships viewable by profile audience"
  ON public.friendships FOR SELECT TO authenticated
  USING (private.can_view_friendship_row(user_id, friend_id));

DROP POLICY IF EXISTS "Group members viewable by group audience" ON public.community_group_members;
CREATE POLICY "Group members viewable by group audience"
  ON public.community_group_members FOR SELECT TO authenticated
  USING (private.can_view_group_member_rows(group_id));

DROP POLICY IF EXISTS "Page members viewable by page audience" ON public.page_members;
CREATE POLICY "Page members viewable by page audience"
  ON public.page_members FOR SELECT TO authenticated
  USING (private.can_view_page_member_rows(page_id));

DROP POLICY IF EXISTS "Page admins can manage members" ON public.page_members;
CREATE POLICY "Page admins can manage members"
  ON public.page_members FOR ALL TO authenticated
  USING (private.is_page_owner(page_id))
  WITH CHECK (private.is_page_owner(page_id));

DROP POLICY IF EXISTS "Comments viewable with their post" ON public.comments;
CREATE POLICY "Comments viewable with their post"
  ON public.comments FOR SELECT TO authenticated
  USING (private.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Comment reactions viewable with their post" ON public.comment_reactions;
CREATE POLICY "Comment reactions viewable with their post"
  ON public.comment_reactions FOR SELECT TO authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.comments AS c
      WHERE c.id = comment_reactions.comment_id
        AND private.can_view_post_activity(c.post_id)
    )
  );

DROP POLICY IF EXISTS "Likes viewable with their post" ON public.likes;
CREATE POLICY "Likes viewable with their post"
  ON public.likes FOR SELECT TO authenticated
  USING (private.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Pinned posts viewable with their post" ON public.pinned_posts;
CREATE POLICY "Pinned posts viewable with their post"
  ON public.pinned_posts FOR SELECT TO authenticated
  USING (private.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Post media viewable with their post" ON public.post_media;
CREATE POLICY "Post media viewable with their post"
  ON public.post_media FOR SELECT TO authenticated
  USING (private.can_view_post_activity(post_id));

DROP POLICY IF EXISTS "Reactions viewable with their post" ON public.post_reactions;
CREATE POLICY "Reactions viewable with their post"
  ON public.post_reactions FOR SELECT TO authenticated
  USING (private.can_view_post_activity(post_id));

CREATE POLICY "Feed ranking scores remain server-only"
  ON public.post_rankings FOR SELECT TO authenticated
  USING (false);

DROP FUNCTION public.can_view_friendship_row(uuid, uuid);
DROP FUNCTION public.can_view_group_member_rows(uuid);
DROP FUNCTION public.can_view_page_member_rows(uuid);
DROP FUNCTION public.is_page_owner(uuid);
DROP FUNCTION public.can_view_post_activity(uuid);