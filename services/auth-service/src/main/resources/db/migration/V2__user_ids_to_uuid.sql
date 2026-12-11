-- Phase 1: user account ids become UUIDs (ARCHITECTURE.md section 9). Existing rows get a random
-- UUID; new rows get a UUIDv7 from the application. No version column: concurrency control is
-- pessimistic (docs/adr/0001-pessimistic-locking.md).
ALTER TABLE users ADD COLUMN uuid_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE users DROP CONSTRAINT users_pkey;
ALTER TABLE users DROP COLUMN id;
ALTER TABLE users RENAME COLUMN uuid_id TO id;
ALTER TABLE users ALTER COLUMN id DROP DEFAULT;
ALTER TABLE users ADD CONSTRAINT users_pkey PRIMARY KEY (id);
