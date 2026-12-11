-- Wallet context, schema "wallet" (created by Flyway via spring.flyway.schemas).
-- No version column: concurrency control is pessimistic (docs/adr/0001-pessimistic-locking.md).
CREATE TABLE wallet (
    player_id   UUID         PRIMARY KEY,               -- = player id = user account id
    opened_at   TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);

-- One row per currency. Whole units; wallets never go negative.
CREATE TABLE wallet_balance (
    player_id  UUID         NOT NULL REFERENCES wallet (player_id),
    currency   VARCHAR(30)  NOT NULL CHECK (currency IN ('CASH', 'CREDITS', 'PRESTIGE', 'RESEARCH_POINTS')),
    amount     BIGINT       NOT NULL CHECK (amount >= 0),
    PRIMARY KEY (player_id, currency)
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

CREATE TABLE processed_event (
    consumer      VARCHAR(100) NOT NULL,
    event_id      UUID         NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);
