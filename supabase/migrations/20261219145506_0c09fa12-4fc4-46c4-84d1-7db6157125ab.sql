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
              p.circle_id IS NULL
              AND p.visibility = 'public'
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