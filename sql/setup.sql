\set ON_ERROR_STOP on
BEGIN;
SELECT pg_advisory_xact_lock(hashtext('music-recommendations setup')::bigint);
SET LOCAL search_path TO public;
-- The schema and its seed data are committed together.
SELECT to_regclass('public.app_user') IS NULL AS needs_setup \gset
\if :needs_setup
\ir 01-schema.sql
\ir 02-fixture.sql
\endif
COMMIT;
