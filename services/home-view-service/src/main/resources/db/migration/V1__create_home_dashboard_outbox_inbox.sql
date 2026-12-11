-- Home screen read model (ARCHITECTURE.md section 6), schema "home_view".
-- A section's columns are NULL until its first event. *_event_at = occurredAt of the last applied
-- event per source; older events are ignored (order tolerance without version columns, ADR 0001).
-- Airline, routes and badges columns arrive with the contexts that feed them.
CREATE TABLE home_dashboard (
    player_id        UUID         PRIMARY KEY,
    display_name     VARCHAR(50),
    avatar_url       VARCHAR(500),
    rank             INT,
    player_event_at  TIMESTAMPTZ,
    cash             BIGINT,
    credits          BIGINT,
    prestige         BIGINT,
    research_points  BIGINT,
    wallet_event_at  TIMESTAMPTZ,
    updated_at       TIMESTAMPTZ  NOT NULL
);

-- The outbox library maps both tables; this service publishes nothing but Hibernate validates them.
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
