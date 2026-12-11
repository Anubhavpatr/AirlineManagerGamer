-- Paid route audits (docs/adr/0015-network-hubs-audits-and-pricing.md). No integration events.
CREATE TABLE route_audit (
    audit_id                      UUID              PRIMARY KEY,
    player_id                     UUID              NOT NULL,
    hub_id                        UUID              NOT NULL REFERENCES hub (hub_id),
    -- Snapshots of both airports' market data, taken from world-service at request time.
    origin_iata                   VARCHAR(3)        NOT NULL,
    origin_lat                    DOUBLE PRECISION  NOT NULL,
    origin_lon                    DOUBLE PRECISION  NOT NULL,
    origin_runway_category        INT               NOT NULL,
    origin_annual_passengers      BIGINT            NOT NULL,
    origin_traffic_stars          INT               NOT NULL,
    origin_tax_per_flight         BIGINT            NOT NULL,
    destination_iata              VARCHAR(3)        NOT NULL,
    destination_lat               DOUBLE PRECISION  NOT NULL,
    destination_lon               DOUBLE PRECISION  NOT NULL,
    destination_runway_category   INT               NOT NULL,
    destination_annual_passengers BIGINT            NOT NULL,
    destination_traffic_stars     INT               NOT NULL,
    destination_tax_per_flight    BIGINT            NOT NULL,
    distance_km                   BIGINT            NOT NULL CHECK (distance_km >= 0),
    cost                          BIGINT            NOT NULL CHECK (cost > 0),   -- the fee, whole CASH units
    debit_request_id              UUID              NOT NULL,
    refund_request_id             UUID,
    status                        VARCHAR(20)       NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'COMPLETED', 'CANCELLED')),
    cancel_reason                 VARCHAR(100),
    requested_at                  TIMESTAMPTZ       NOT NULL,
    completed_at                  TIMESTAMPTZ,
    cancelled_at                  TIMESTAMPTZ,
    -- The result, computed when the fee was confirmed. All null until COMPLETED.
    result_route_category         INT,
    result_traffic_stars          INT,
    result_tax_per_flight         BIGINT,
    result_demand_economy         BIGINT,
    result_demand_business        BIGINT,
    result_demand_first           BIGINT,
    result_gross_price            BIGINT,
    result_discount_percent       INT,
    result_price                  BIGINT,
    result_routes_opened_at_hub   INT,
    result_next_discount_percent  INT,
    CHECK (origin_iata <> destination_iata),
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK (refund_request_id IS NULL OR status = 'CANCELLED'),
    CHECK ((status = 'COMPLETED') = (result_price IS NOT NULL))
);

CREATE UNIQUE INDEX ux_route_audit_debit_request ON route_audit (debit_request_id);
CREATE UNIQUE INDEX ux_route_audit_refund_request ON route_audit (refund_request_id) WHERE refund_request_id IS NOT NULL;
CREATE INDEX ix_route_audit_player ON route_audit (player_id, requested_at);
CREATE INDEX ix_route_audit_pending_payment ON route_audit (requested_at) WHERE status = 'PENDING_PAYMENT';
