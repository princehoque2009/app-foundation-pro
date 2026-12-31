-- Personal circle bookmarks and a narrowly scoped owner-only pin operation.
CREATE TABLE IF NOT EXISTS public.circle_post_bookmarks (
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  post_id uuid NOT NULL REFERENCES public.community_group_posts(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, post_id)
);
ALTER TABLE public.circle_post_bookmarks ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.circle_post_bookmarks FROM anon, PUBLIC;
GRANT SELECT, INSERT, DELETE ON public.circle_post_bookmarks TO authenticated;
GRANT ALL ON public.circle_post_bookmarks TO service_role;
DROP POLICY IF EXISTS "Read own circle bookmarks" ON public.circle_post_bookmarks;
CREATE POLICY "Read own circle bookmarks" ON public.circle_post_bookmarks
  FOR SELECT TO authenticated USING (user_id = (SELECT auth.uid()));
DROP POLICY IF EXISTS "Save visible circle posts" ON public.circle_post_bookmarks;
CREATE POLICY "Save visible circle posts" ON public.circle_post_bookmarks
  FOR INSERT TO authenticated WITH CHECK (
    user_id = (SELECT auth.uid())
    AND EXISTS (SELECT 1 FROM public.community_group_posts p WHERE p.id = circle_post_bookmarks.post_id)
  );
DROP POLICY IF EXISTS "Remove own circle bookmarks" ON public.circle_post_bookmarks;
CREATE POLICY "Remove own circle bookmarks" ON public.circle_post_bookmarks
  FOR DELETE TO authenticated USING (user_id = (SELECT auth.uid()));

CREATE OR REPLACE FUNCTION public.set_circle_post_pin(p_post_id uuid, p_pinned boolean)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF auth.uid() IS NULL OR p_pinned IS NULL THEN
    RAISE EXCEPTION 'Not authorized' USING ERRCODE = '42501';
  END IF;
  UPDATE public.community_group_posts p
    SET is_pinned = p_pinned
    WHERE p.id = p_post_id
    AND EXISTS (SELECT 1 FROM public.community_groups g
      WHERE g.id = p.group_id AND g.created_by = auth.uid());
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Only the circle owner can pin posts' USING ERRCODE = '42501';
  END IF;
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION public.set_circle_post_pin(uuid, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_circle_post_pin(uuid, boolean) TO authenticated;
