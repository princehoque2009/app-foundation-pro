-- Periodically retry transient failures and recover expired worker leases.
-- Hosted Supabase pg_cron is installed in pg_catalog per official docs.
CREATE EXTENSION IF NOT EXISTS pg_cron WITH SCHEMA pg_catalog;
GRANT USAGE ON SCHEMA cron TO postgres;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA cron TO postgres;

-- Named scheduling is idempotent: scheduling the same name updates its existing job.
SELECT cron.schedule(
  'prangon-notification-push-drain',
  '* * * * *',
  $$SELECT public.request_notification_push_drain();$$
);
