-- A previous policy hid expired notes from their owners. PostgREST upsert
-- uses ON CONFLICT (user_id) DO UPDATE; PostgreSQL must also be able to SELECT
-- the existing row, even if expired. Keep other users' notes audience-scoped.
DROP POLICY IF EXISTS "Authenticated users can view active notes" ON public.user_notes;
DROP POLICY IF EXISTS "Users can view their own and permitted active notes" ON public.user_notes;
CREATE POLICY "Users can view their own and permitted active notes"
  ON public.user_notes FOR SELECT TO authenticated
  USING (
    (SELECT auth.uid()) = user_id
    OR (
      expires_at > now()
      AND (
        audience = 'everyone'
        OR (
          audience = 'followers'
          AND EXISTS (
            SELECT 1 FROM public.friendships AS f
            WHERE f.user_id = (SELECT auth.uid()) AND f.friend_id = user_notes.user_id
          )
        )
      )
    )
  );

-- Realtime is an optimization; leave an absent publication alone on local/test DBs.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime')
    AND NOT EXISTS (
      SELECT 1 FROM pg_publication_tables
      WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'user_notes'
    )
  THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.user_notes;
  END IF;
END $$;
