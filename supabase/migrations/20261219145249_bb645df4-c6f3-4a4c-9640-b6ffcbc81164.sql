DROP POLICY IF EXISTS "Feed ranking scores remain server-only" ON public.post_rankings;
REVOKE SELECT ON public.post_rankings FROM anon, authenticated;
CREATE POLICY "Feed rankings available only to server role"
  ON public.post_rankings FOR SELECT TO service_role
  USING (true);