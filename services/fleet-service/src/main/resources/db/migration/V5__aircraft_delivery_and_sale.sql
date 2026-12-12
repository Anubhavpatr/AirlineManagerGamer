-- Round 6, ADR 0020: delivery delay and selling an aircraft.
--   PENDING_PAYMENT ──paid──► IN_DELIVERY ──due──► IN_SERVICE ──sold──► SOLD
-- Existing rows are not touched: IN_SERVICE aircraft stay in service, pending ones are delivered with
-- a delay once paid. No version columns: locking is pessimistic (ADR 0001).

ALTER TABLE aircraft ADD COLUMN delivery_due_at TIMESTAMPTZ;  -- set while IN_DELIVERY
ALTER TABLE aircraft ADD COLUMN sold_at         TIMESTAMPTZ;  -- set once SOLD

-- V1 created these checks without names, so drop them by what they say:
--   the status list, and "IN_SERVICE exactly when delivered_at is set".
DO $$
DECLARE
    c RECORD;
BEGIN
    FOR c IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'aircraft'::regclass
          AND contype = 'c'
          AND (pg_get_constraintdef(oid) LIKE '%PENDING_PAYMENT%'
               OR pg_get_constraintdef(oid) LIKE '%delivered_at IS NOT NULL%')
    LOOP
        EXECUTE format('ALTER TABLE aircraft DROP CONSTRAINT %I', c.conname);
    END LOOP;
    FOR c IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'aircraft_money_request'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%CHECK_A%'
    LOOP
        EXECUTE format('ALTER TABLE aircraft_money_request DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;

ALTER TABLE aircraft
    ADD CONSTRAINT ck_aircraft_status
        CHECK (status IN ('PENDING_PAYMENT', 'IN_DELIVERY', 'IN_SERVICE', 'CANCELLED', 'SOLD')),
    ADD CONSTRAINT ck_aircraft_delivered
        CHECK ((status IN ('IN_SERVICE', 'SOLD')) = (delivered_at IS NOT NULL)),
    ADD CONSTRAINT ck_aircraft_delivery_due
        CHECK ((status = 'IN_DELIVERY') = (delivery_due_at IS NOT NULL)),
    ADD CONSTRAINT ck_aircraft_sold
        CHECK ((status = 'SOLD') = (sold_at IS NOT NULL));
-- Unchanged from V1: "route_id IS NULL OR status = 'IN_SERVICE'" (a sold or delivering aircraft flies nothing).

-- SALE: the sale's credit (wallet.CreditRequested, reason aircraft.sale), recorded settled (PAID).
ALTER TABLE aircraft_money_request
    ADD CONSTRAINT ck_money_request_purpose
        CHECK (purpose IN ('PURCHASE', 'CHECK_A', 'CHECK_D', 'SALE'));

-- The delivery job's claim: due aircraft in delivery, earliest first (FOR UPDATE SKIP LOCKED).
CREATE INDEX ix_aircraft_delivery_due ON aircraft (delivery_due_at, aircraft_id) WHERE status = 'IN_DELIVERY';

-- At most one sale per aircraft (backstop for the row lock); ux_money_request_pending (V1) still
-- keeps at most one pending request per aircraft.
CREATE UNIQUE INDEX ux_money_request_sale ON aircraft_money_request (aircraft_id) WHERE purpose = 'SALE';
