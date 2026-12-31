-- A reaction is only visible and writable while its parent note is visible
-- to the acting user. Use the note's own RLS (including Close Friends) as
-- the single source of truth instead of reimplementing outdated audiences.
DROP POLICY IF EXISTS "Note reactions viewable with their note" ON public.note_reactions;
CREATE POLICY "Note reactions viewable with their note"
 ON public.note_reactions FOR SELECT TO authenticated
 USING (EXISTS (
   SELECT 1 FROM public.user_notes n
   WHERE n.id=note_reactions.note_id AND n.expires_at>now()
 ));

-- The old guard only enforced Close Friends and allowed writes to otherwise
-- unseen or expired notes. Keep writes fail-closed for every audience.
DROP POLICY IF EXISTS "Close friends note dependency guard" ON public.note_reactions;
DROP POLICY IF EXISTS "Visible active note reaction guard" ON public.note_reactions;
CREATE POLICY "Visible active note reaction guard"
 ON public.note_reactions AS RESTRICTIVE FOR ALL TO PUBLIC
 USING (auth.uid() IS NOT NULL AND EXISTS (
   SELECT 1 FROM public.user_notes n
   WHERE n.id=note_reactions.note_id AND n.expires_at>now()
 ))
 WITH CHECK (auth.uid() IS NOT NULL AND EXISTS (
   SELECT 1 FROM public.user_notes n
   WHERE n.id=note_reactions.note_id AND n.expires_at>now()
 ));
