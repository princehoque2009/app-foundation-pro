-- RLS INSERT/UPSERT/RETURNING checks must inspect the new row directly.
-- A STABLE SECURITY DEFINER lookup by id cannot see an uncommitted newly inserted row
-- in the statement snapshot, causing false denials for legitimate owners.
DROP POLICY IF EXISTS "Close friends post privacy guard" ON public.posts;
CREATE POLICY "Close friends post privacy guard" ON public.posts AS RESTRICTIVE FOR SELECT TO PUBLIC
  USING (visibility IS DISTINCT FROM 'close_friends' OR (
    auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
    AND (user_id=auth.uid() OR private.is_close_friend(user_id))
  ));

DROP POLICY IF EXISTS "Close friends stories privacy guard" ON public.stories;
CREATE POLICY "Close friends stories privacy guard" ON public.stories AS RESTRICTIVE FOR SELECT TO PUBLIC
  USING (visibility IS DISTINCT FROM convert_to('close_friends','UTF8') OR (
    auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
    AND (user_id=auth.uid() OR (
      expires_at>now() AND NOT is_archived
      AND media_url LIKE 'close-friends-media/'||user_id::text||'/story/'||id::text||'/%'
      AND private.is_close_friend(user_id)
    ))
  ));
DROP POLICY IF EXISTS "Close friends stories permitted" ON public.stories;
CREATE POLICY "Close friends stories permitted" ON public.stories FOR SELECT TO authenticated
  USING (visibility=convert_to('close_friends','UTF8') AND expires_at>now() AND
    (user_id=auth.uid() OR (
      NOT is_archived AND media_url LIKE 'close-friends-media/'||user_id::text||'/story/'||id::text||'/%'
      AND private.is_close_friend(user_id)
    ))
  );

DROP POLICY IF EXISTS "Close friends notes privacy guard" ON public.user_notes;
CREATE POLICY "Close friends notes privacy guard" ON public.user_notes AS RESTRICTIVE FOR SELECT TO PUBLIC
  USING (audience IS DISTINCT FROM 'close_friends' OR (
    auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
    AND (user_id=auth.uid() OR (expires_at>now() AND private.is_close_friend(user_id)))
  ));
DROP POLICY IF EXISTS "Close friends notes permitted" ON public.user_notes;
CREATE POLICY "Close friends notes permitted" ON public.user_notes FOR SELECT TO authenticated
  USING (audience='close_friends' AND (user_id=auth.uid() OR (expires_at>now() AND private.is_close_friend(user_id))));

-- Restrictive policies are also evaluated for the anon role on public rows.
-- The helper fails closed without a verified authenticated identity.
GRANT EXECUTE ON FUNCTION private.is_close_friend(uuid) TO anon;
