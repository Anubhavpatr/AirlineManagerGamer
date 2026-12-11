-- Transactional outbox and consumer inbox (ARCHITECTURE.md section 7).
CREATE TABLE outbox_event (
    id              UUID PRIMARY KEY,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(150) NOT NULL,
    event_version   INT          NOT NULL,
    topic           VARCHAR(200) NOT NULL,
    payload         JSONB        NOT NULL,
    occurred_at     TIMESTAMPTZ  NOT NULL,
    published_at    TIMESTAMPTZ,
    attempts        INT          NOT NULL DEFAULT 0,
    last_error      TEXT
);
CREATE INDEX ix_outbox_unpublished ON outbox_event (occurred_at) WHERE published_at IS NULL;

CREATE TABLE processed_event (
    consumer      VARCHAR(100) NOT NULL,
    event_id      UUID         NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);

-- Backfill: user accounts created before the outbox existed were never announced. Emit one
-- identity.UserRegistered (v1) per existing account so downstream contexts (Player) see them.
INSERT INTO outbox_event (id, aggregate_type, aggregate_id, event_type, event_version, topic, payload, occurred_at)
SELECT gen_random_uuid(),
       'UserAccount',
       u.id::text,
       'identity.UserRegistered',
       1,
       'identity.user.events.v1',
       jsonb_build_object('userId', u.id::text, 'username', u.username, 'email', u.email),
       u.created_at
  FROM users u;
