-- World context, schema "world" (created by Flyway via spring.flyway.schemas).
-- No version column: concurrency control is pessimistic (docs/adr/0001-pessimistic-locking.md).

-- The game clock. Exactly one world ('main'). Game time is derived, never stored:
-- game time at real instant t = game_epoch + (t - started_at) * speed.
CREATE TABLE game_world (
    id          VARCHAR(20)  PRIMARY KEY CHECK (id = 'main'),
    game_epoch  TIMESTAMPTZ  NOT NULL,
    started_at  TIMESTAMPTZ  NOT NULL,
    speed       INT          NOT NULL CHECK (speed BETWEEN 1 AND 86400)
);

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

-- This service consumes nothing yet, but the outbox library maps the table and Hibernate validates it.
CREATE TABLE processed_event (
    consumer      VARCHAR(100) NOT NULL,
    event_id      UUID         NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);
