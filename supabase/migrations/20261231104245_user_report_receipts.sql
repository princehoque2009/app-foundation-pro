-- Reporter-visible receipts must not return staff notes, descriptions,
-- reported identities or target content. Keep existing staff policies and the
-- existing ordinary reporter INSERT route intact.
BEGIN;
CREATE OR REPLACE FUNCTION public.get_my_report_receipts()
RETURNS TABLE (id uuid, report_type text, status text, created_at timestamptz, updated_at timestamptz)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT r.id, r.report_type, r.status, r.created_at, r.updated_at
  FROM public.reports AS r
  WHERE r.reporter_id = auth.uid()
    AND auth.uid() IS NOT NULL
    AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
  ORDER BY r.created_at DESC, r.id DESC
  LIMIT 200;
$$;
REVOKE ALL ON FUNCTION public.get_my_report_receipts() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_report_receipts() TO authenticated;

-- The only regular-user SELECT in the base schema is this own-row full-table
-- policy. The receipt RPC replaces it so direct REST cannot ask for admin_notes.
-- Existing admins (and any independently authorized staff) retain their own
-- policies unchanged.
DROP POLICY IF EXISTS "Users can view their own reports" ON public.reports;

-- An ordinary report submission must start pending and cannot manufacture an
-- admin response or misleading receipt timestamp through direct REST INSERT.
CREATE OR REPLACE FUNCTION public.normalize_new_user_report()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  IF auth.uid() IS NOT NULL AND NEW.reporter_id = auth.uid() THEN
    NEW.status := 'pending';
    NEW.admin_notes := NULL;
    NEW.created_at := now();
    NEW.updated_at := now();
  END IF;
  RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION public.normalize_new_user_report() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS normalize_new_user_report ON public.reports;
CREATE TRIGGER normalize_new_user_report BEFORE INSERT ON public.reports
FOR EACH ROW EXECUTE FUNCTION public.normalize_new_user_report();
COMMIT;
