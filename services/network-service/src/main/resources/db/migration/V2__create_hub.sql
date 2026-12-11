-- Hubs: airports a player owns; routes start at one (docs/adr/0015-network-hubs-audits-and-pricing.md).
-- No version column: locking is pessimistic (ADR 0001).
CREATE TABLE hub (
    hub_id             UUID              PRIMARY KEY,
    player_id          UUID              NOT NULL,
    -- Snapshot of the airport, copied from world-service when the hub was bought.
    iata               VARCHAR(3)        NOT NULL,
    name               VARCHAR(200)      NOT NULL,
    city               VARCHAR(200)      NOT NULL,
    country_code       VARCHAR(2)        NOT NULL,
    country_name       VARCHAR(200),
    continent          VARCHAR(2),
    latitude           DOUBLE PRECISION  NOT NULL,
    longitude          DOUBLE PRECISION  NOT NULL,
    runway_category    INT               NOT NULL CHECK (runway_category BETWEEN 1 AND 10),
    annual_passengers  BIGINT            NOT NULL CHECK (annual_passengers >= 0),
    traffic_stars      INT               NOT NULL CHECK (traffic_stars BETWEEN 1 AND 5),
    tax_per_flight     BIGINT            NOT NULL CHECK (tax_per_flight >= 0),
    -- Purchase.
    price              BIGINT            NOT NULL CHECK (price >= 0),          -- whole CASH units
    free               BOOLEAN           NOT NULL,                             -- the player's first hub
    debit_request_id   UUID,                                                   -- null for the free hub
    refund_request_id  UUID,                                                   -- a late payment's wallet.CreditRequested
    status             VARCHAR(20)       NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'CANCELLED')),
    cancel_reason      VARCHAR(100),
    requested_at       TIMESTAMPTZ       NOT NULL,
    active_at          TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    CHECK (free = (price = 0)),
    CHECK (free = (debit_request_id IS NULL)),
    CHECK (NOT free OR status = 'ACTIVE'),
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK (refund_request_id IS NULL OR status = 'CANCELLED')
);

-- Wallet answers find their hub by request id.
CREATE UNIQUE INDEX ux_hub_debit_request ON hub (debit_request_id) WHERE debit_request_id IS NOT NULL;
CREATE UNIQUE INDEX ux_hub_refund_request ON hub (refund_request_id) WHERE refund_request_id IS NOT NULL;
-- At most one pending or active hub per player and airport, and one free hub per player. Backstops:
-- the application takes an advisory lock on the player's hubs before checking.
CREATE UNIQUE INDEX ux_hub_open_airport ON hub (player_id, iata) WHERE status IN ('PENDING_PAYMENT', 'ACTIVE');
CREATE UNIQUE INDEX ux_hub_free ON hub (player_id) WHERE free;
CREATE INDEX ix_hub_player ON hub (player_id, requested_at);
-- The payment timeout job.
CREATE INDEX ix_hub_pending_payment ON hub (requested_at) WHERE status = 'PENDING_PAYMENT';
