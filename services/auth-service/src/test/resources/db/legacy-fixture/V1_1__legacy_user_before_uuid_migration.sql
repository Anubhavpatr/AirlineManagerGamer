-- Test-only: a user account created by the pre-hexagonal auth-service (BIGSERIAL id, no outbox).
-- Runs between V1 and V2 so the integration test exercises the UUID migration and the backfill.
INSERT INTO users (username, email, password_hash, created_at)
VALUES ('legacy-pilot', 'legacy@example.com', '$2a$10$abcdefghijklmnopqrstuuF0uJ0e7fXjYgZr0dV5x1i3mJ6v2a9Ka', '2026-01-01T00:00:00Z');
