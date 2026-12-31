-- Nitro is a free cosmetic theme now. Extend the existing choice constraint
-- without modifying profile rows, verification, paid entitlements or balances.
ALTER TABLE public.profiles DROP CONSTRAINT IF EXISTS profiles_profile_theme_check;
ALTER TABLE public.profiles ADD CONSTRAINT profiles_profile_theme_check
  CHECK (profile_theme IN ('default','yellow','mono','nitro','ocean','rosewood','forest','aurora'));

-- Keep the old RPC signature/grants for older clients and historical trial
-- metadata, but never revert someone's cosmetic selection or remove their
-- banner now that the Nitro appearance is no longer a trial feature.
CREATE OR REPLACE FUNCTION public.revert_expired_nitro_trials()
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path TO public AS $$
BEGIN
  UPDATE public.nitro_trials
  SET is_expired=true
  WHERE COALESCE(is_expired,false)=false
    AND (expires_at<=now() OR started_at<=now()-interval '24 hours');
END;
$$;
