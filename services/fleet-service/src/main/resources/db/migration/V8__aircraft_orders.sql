-- Round 11 (brief Part 2, ADR 0039): multiple-aircraft orders with a purchase discount.
--   PAYMENT_PENDING ──paid──► PAID ──fulfilment──► COMPLETED
--          ├──rejected──► REJECTED
--          └──timeout───► TIMED_OUT (a late debit is refunded once: refund_request_id)
-- One wallet.DebitRequested (aircraft.purchase) for the whole order under request_id; the job
-- fleet.order-fulfilment then creates one aircraft per mini transaction (id v5 order:<orderId>:<n>,
-- the aircraft PK is the backstop), created += 1, COMPLETED at quantity.
-- Existing tables are not touched. No version columns: locking is pessimistic (ADR 0001).

CREATE TABLE aircraft_order (
    order_id           UUID          PRIMARY KEY,
    player_id          UUID          NOT NULL,
    model_id           VARCHAR(10)   NOT NULL REFERENCES aircraft_model (model_id),
    economy            INT           NOT NULL CHECK (economy >= 0),
    business           INT           NOT NULL CHECK (business >= 0),
    first              INT           NOT NULL CHECK (first >= 0),
    quantity           INT           NOT NULL CHECK (quantity BETWEEN 1 AND 10),
    unit_price         BIGINT        NOT NULL CHECK (unit_price > 0),      -- whole CASH units
    discount_bp        INT           NOT NULL CHECK (discount_bp BETWEEN 0 AND 10000),
    total              BIGINT        NOT NULL CHECK (total > 0),
    request_id         UUID          NOT NULL UNIQUE,                      -- requestId of wallet.DebitRequested
    status             VARCHAR(20)   NOT NULL,
    created            INT           NOT NULL CHECK (created >= 0),
    requested_at       TIMESTAMPTZ   NOT NULL,
    resolved_at        TIMESTAMPTZ,                                        -- the wallet's answer or the timeout
    refund_request_id  UUID          UNIQUE,                               -- wallet.CreditRequested of a late debit
    CONSTRAINT ck_aircraft_order_status
        CHECK (status IN ('PAYMENT_PENDING', 'PAID', 'COMPLETED', 'REJECTED', 'TIMED_OUT')),
    CONSTRAINT ck_aircraft_order_total CHECK (total = quantity * unit_price),
    CONSTRAINT ck_aircraft_order_created CHECK (created <= quantity),
    CONSTRAINT ck_aircraft_order_created_paid CHECK (created = 0 OR status IN ('PAID', 'COMPLETED')),
    CONSTRAINT ck_aircraft_order_completed CHECK (status <> 'COMPLETED' OR created = quantity),
    CONSTRAINT ck_aircraft_order_resolved CHECK ((status = 'PAYMENT_PENDING') = (resolved_at IS NULL)),
    CONSTRAINT ck_aircraft_order_refund CHECK (refund_request_id IS NULL OR status = 'TIMED_OUT')
);

CREATE INDEX ix_aircraft_order_player ON aircraft_order (player_id, requested_at);
-- The fulfilment job's claim (keyset by order id, FOR UPDATE SKIP LOCKED).
CREATE INDEX ix_aircraft_order_paid ON aircraft_order (order_id) WHERE status = 'PAID';
-- The payment timeout job's order claim.
CREATE INDEX ix_aircraft_order_pending_since ON aircraft_order (requested_at, order_id)
    WHERE status = 'PAYMENT_PENDING';

-- Fleet's replica of research.ResearchCompleted PURCHASE_DISCOUNT_CAP_BP (the player's total cap in
-- basis points). Inserted with the base cap 600 ON CONFLICT DO NOTHING, then raised under
-- PESSIMISTIC_WRITE when a larger value arrives (largest wins; completed_at NULL = base, no research).
CREATE TABLE purchase_discount_cap (
    player_id     UUID          PRIMARY KEY,
    cap_bp        INT           NOT NULL CHECK (cap_bp BETWEEN 0 AND 10000),
    completed_at  TIMESTAMPTZ
);
