-- Additive country privacy migration. Existing profiles.country values remain
-- public exactly as before, subject to existing profile-row visibility policies.
-- A private row means hide the country; public.profiles.country is then NULL.
-- Deploy only after review/staging. No legacy public value is backfilled or changed.
BEGIN;
CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC;

CREATE TABLE IF NOT EXISTS private.profile_country_hidden (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  country text
);
ALTER TABLE private.profile_country_hidden ENABLE ROW LEVEL SECURITY;
-- No direct table access, including owner via SELECT *. Only narrowly scoped
-- authenticated SECURITY DEFINER RPCs below can read/write the chosen value.
REVOKE ALL ON TABLE private.profile_country_hidden FROM PUBLIC,anon,authenticated,service_role;

-- Legacy clients still write profiles.country directly. If the account has
-- intentionally hidden its country, never publish the incoming value and never
-- replace/erase the saved choice (legacy writes may contain stale or empty data).
-- Only the new owner RPC can modify a hidden choice or toggle visibility.
CREATE OR REPLACE FUNCTION private.guard_hidden_profile_country()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
  IF EXISTS(SELECT 1 FROM private.profile_country_hidden h WHERE h.user_id=NEW.id) THEN
    NEW.country := NULL;
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.guard_hidden_profile_country() FROM PUBLIC,anon,authenticated,service_role;
DROP TRIGGER IF EXISTS guard_hidden_profile_country ON public.profiles;
CREATE TRIGGER guard_hidden_profile_country BEFORE UPDATE OF country ON public.profiles
FOR EACH ROW EXECUTE FUNCTION private.guard_hidden_profile_country();

CREATE OR REPLACE FUNCTION public.get_my_profile_country(p_expected_user uuid)
RETURNS TABLE(country text, show_country boolean)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid();
BEGIN
  IF actor IS NULL OR p_expected_user IS DISTINCT FROM actor OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501';
  END IF;
  RETURN QUERY SELECT CASE WHEN h.user_id IS NULL THEN p.country ELSE h.country END,
                      h.user_id IS NULL
    FROM public.profiles p LEFT JOIN private.profile_country_hidden h ON h.user_id=p.id
   WHERE p.id=actor;
  IF NOT FOUND THEN RAISE EXCEPTION 'Profile unavailable' USING ERRCODE='42501'; END IF;
END;
$$;
REVOKE ALL ON FUNCTION public.get_my_profile_country(uuid) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.get_my_profile_country(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.set_my_profile_country(p_expected_user uuid,p_country text,p_show_country boolean)
RETURNS TABLE(country text,show_country boolean)
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); chosen text; public_value text; previous_choice text; hidden_exists boolean;
BEGIN
  IF actor IS NULL OR p_expected_user IS DISTINCT FROM actor OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) OR p_show_country IS NULL THEN
    RAISE EXCEPTION 'Authentication and visibility are required' USING ERRCODE='42501';
  END IF;
  -- Lock profile first, before reading/mutating the private row or projection.
  -- Both an ordinary UPDATE and this RPC lock the same profile row, so a stale
  -- legacy country update cannot race the hide/unhide transaction.
  SELECT p.country INTO public_value FROM public.profiles p WHERE p.id=actor FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Profile unavailable' USING ERRCODE='42501'; END IF;

  SELECT h.country INTO previous_choice FROM private.profile_country_hidden h WHERE h.user_id=actor;
  hidden_exists:=FOUND;
  IF NOT hidden_exists THEN previous_choice:=public_value; END IF;
  chosen:=CASE WHEN p_country IS NULL OR btrim(p_country)='' THEN NULL ELSE p_country END;
  -- Retain unknown/legacy text without rewriting an existing value on toggle.
  -- New arbitrary choices are bounded, but an unchanged legacy value can still
  -- be hidden with no destructive normalization.
  IF char_length(chosen)>150 AND chosen IS DISTINCT FROM previous_choice THEN
    RAISE EXCEPTION 'Country value too long' USING ERRCODE='22001';
  END IF;
  IF p_show_country THEN
    DELETE FROM private.profile_country_hidden WHERE user_id=actor;
    UPDATE public.profiles p SET country=chosen WHERE p.id=actor;
  ELSE
    INSERT INTO private.profile_country_hidden(user_id,country) VALUES(actor,chosen)
    ON CONFLICT(user_id) DO UPDATE SET country=excluded.country;
    UPDATE public.profiles p SET country=NULL WHERE p.id=actor;
  END IF;
  RETURN QUERY SELECT chosen,p_show_country;
END;
$$;
REVOKE ALL ON FUNCTION public.set_my_profile_country(uuid,text,boolean) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.set_my_profile_country(uuid,text,boolean) TO authenticated;
COMMIT;
