\set ON_ERROR_STOP on
BEGIN;
SELECT pg_advisory_xact_lock(hashtext('music-recommendations setup')::bigint);
\ir 01-schema.sql
\ir 02-fixture.sql
COMMIT;
