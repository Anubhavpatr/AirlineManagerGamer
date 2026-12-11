-- Network context, schema "network" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0008-network-context.md. No version column: locking is pessimistic (ADR 0001).
CREATE TABLE route (
    route_id           UUID              PRIMARY KEY,
    player_id          UUID              NOT NULL,             -- owner (= player id = user account id)
    -- Snapshot of both airports, copied from world-service when the route was requested.
    origin_iata        VARCHAR(3)        NOT NULL,
    origin_lat         DOUBLE PRECISION  NOT NULL,
    origin_lon         DOUBLE PRECISION  NOT NULL,
    destination_iata   VARCHAR(3)        NOT NULL,
    destination_lat    DOUBLE PRECISION  NOT NULL,
    destination_lon    DOUBLE PRECISION  NOT NULL,
    -- The unordered airport pair, sorted: DXB-LHR and LHR-DXB are both stored as (DXB, LHR).
    pair_first         VARCHAR(3)        NOT NULL,
    pair_second        VARCHAR(3)        NOT NULL,
    distance_km        BIGINT            NOT NULL CHECK (distance_km >= 0),
    opening_cost       BIGINT            NOT NULL CHECK (opening_cost >= 0),  -- whole CASH units
    debit_request_id   UUID              NOT NULL,             -- requestId of wallet.DebitRequested
    refund_request_id  UUID,                                   -- requestId of a compensating wallet.CreditRequested
    status             VARCHAR(20)       NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'CANCELLED', 'CLOSED')),
    cancel_reason      VARCHAR(100),
    requested_at       TIMESTAMPTZ       NOT NULL,
    opened_at          TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    closed_at          TIMESTAMPTZ,
    CHECK (origin_iata <> destination_iata),
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK (refund_request_id IS NULL OR status = 'CANCELLED')
);

-- Wallet answers find their route by request id.
CREATE UNIQUE INDEX ux_route_debit_request ON route (debit_request_id);
CREATE UNIQUE INDEX ux_route_refund_request ON route (refund_request_id) WHERE refund_request_id IS NOT NULL;
-- At most one pending or active route per player and airport pair. Backstop: the application
-- takes an advisory lock on (player, pair) before checking.
CREATE UNIQUE INDEX ux_route_open_pair ON route (player_id, pair_first, pair_second)
    WHERE status IN ('PENDING_PAYMENT', 'ACTIVE');
CREATE INDEX ix_route_player ON route (player_id, requested_at);
-- The payment timeout job.
CREATE INDEX ix_route_pending_payment ON route (requested_at) WHERE status = 'PENDING_PAYMENT';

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
