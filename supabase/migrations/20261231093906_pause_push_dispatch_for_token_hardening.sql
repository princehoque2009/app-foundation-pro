-- Temporarily pause HTTP queue dispatch while replacing the header credential with single-use signed tokens. Durable jobs continue to accumulate and client-scoped dispatch remains available.
CREATE OR REPLACE FUNCTION public.request_notification_push_drain() RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$ BEGIN RETURN; END; $$;
DO $$ DECLARE sid uuid; BEGIN SELECT id INTO sid FROM vault.secrets WHERE name='prangon_push_dispatch_token' LIMIT 1;
IF sid IS NOT NULL THEN PERFORM vault.update_secret(sid, replace(gen_random_uuid()::text,'-','')||replace(gen_random_uuid()::text,'-',''),NULL,NULL,NULL); END IF;
END $$;
