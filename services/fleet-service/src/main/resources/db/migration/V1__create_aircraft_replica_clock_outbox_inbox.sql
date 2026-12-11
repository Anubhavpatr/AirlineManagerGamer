-- Fleet context, schema "fleet" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0011-fleet-context.md. No version columns: locking is pessimistic (ADR 0001).

CREATE TABLE aircraft (
    aircraft_id           UUID          PRIMARY KEY,
    player_id             UUID          NOT NULL,              -- owner (= player id = user account id)
    -- Snapshot of the model, copied at purchase (models can be re-seeded).
    model_id              VARCHAR(10)   NOT NULL,
    model_name            VARCHAR(100)  NOT NULL,
    range_km              INT           NOT NULL CHECK (range_km > 0),
    cruise_kmh            INT           NOT NULL CHECK (cruise_kmh > 0),
    category              SMALLINT      NOT NULL CHECK (category BETWEEN 1 AND 10),
    cabin_units           INT           NOT NULL CHECK (cabin_units > 0),
    max_business          INT           NOT NULL CHECK (max_business >= 0),
    max_first             INT           NOT NULL CHECK (max_first >= 0),
    registration          VARCHAR(7)    NOT NULL,              -- AM-XXXX, unique per player
    price                 BIGINT        NOT NULL CHECK (price > 0),  -- whole CASH units
    economy_seats         INT           NOT NULL CHECK (economy_seats >= 0),
    business_seats        INT           NOT NULL CHECK (business_seats >= 0),
    first_seats           INT           NOT NULL CHECK (first_seats >= 0),
    status                VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'IN_SERVICE', 'CANCELLED')),
    cancel_reason         VARCHAR(100),
    -- Assignment (all null when unassigned).
    route_id              UUID,
    weekly_rotations      INT           CHECK (weekly_rotations >= 1),
    round_trip_minutes    BIGINT        CHECK (round_trip_minutes > 0),
    -- Wear state: real instants; wear and age are derived with the cached game clock.
    banked_flown_minutes  BIGINT        NOT NULL CHECK (banked_flown_minutes >= 0),
    segment_started_at    TIMESTAMPTZ   NOT NULL,
    age_started_at        TIMESTAMPTZ   NOT NULL,
    last_check_at         TIMESTAMPTZ,
    ordered_at            TIMESTAMPTZ   NOT NULL,
    delivered_at          TIMESTAMPTZ,
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK ((status = 'IN_SERVICE') = (delivered_at IS NOT NULL)),
    CHECK ((route_id IS NULL) = (weekly_rotations IS NULL) AND (route_id IS NULL) = (round_trip_minutes IS NULL)),
    CHECK (route_id IS NULL OR status = 'IN_SERVICE'),
    CHECK (economy_seats + 2 * business_seats + 3 * first_seats <= cabin_units)
);

-- Backstop for the registration lock (ADR 0001).
CREATE UNIQUE INDEX ux_aircraft_registration ON aircraft (player_id, registration);
CREATE INDEX ix_aircraft_player ON aircraft (player_id, ordered_at);
-- Route closed → its aircraft; the worn-out job pages through assigned aircraft.
CREATE INDEX ix_aircraft_route ON aircraft (route_id) WHERE route_id IS NOT NULL;

-- Every debit asked of the wallet for an aircraft (purchase, checks), child of aircraft.
CREATE TABLE aircraft_money_request (
    request_id         UUID          PRIMARY KEY,              -- requestId of wallet.DebitRequested
    aircraft_id        UUID          NOT NULL REFERENCES aircraft (aircraft_id),
    purpose            VARCHAR(20)   NOT NULL CHECK (purpose IN ('PURCHASE', 'CHECK_A', 'CHECK_D')),
    amount             BIGINT        NOT NULL CHECK (amount > 0),
    state              VARCHAR(20)   NOT NULL CHECK (state IN ('PENDING', 'PAID', 'REJECTED', 'EXPIRED')),
    requested_at       TIMESTAMPTZ   NOT NULL,
    resolved_at        TIMESTAMPTZ,
    refund_request_id  UUID,                                   -- requestId of a compensating wallet.CreditRequested
    CHECK ((state = 'PENDING') = (resolved_at IS NULL)),
    CHECK (refund_request_id IS NULL OR state = 'EXPIRED')
);
CREATE INDEX ix_money_request_aircraft ON aircraft_money_request (aircraft_id);
-- At most one pending money request per aircraft (backstop for the row lock).
CREATE UNIQUE INDEX ux_money_request_pending ON aircraft_money_request (aircraft_id) WHERE state = 'PENDING';
CREATE UNIQUE INDEX ux_money_request_refund ON aircraft_money_request (refund_request_id)
    WHERE refund_request_id IS NOT NULL;
-- The payment timeout job.
CREATE INDEX ix_money_request_pending_since ON aircraft_money_request (requested_at) WHERE state = 'PENDING';

-- Fleet's copy of the players' routes, from network.RouteOpened / network.RouteClosed.
-- A route closed before it was seen open is a tombstone: no airports, distance 0.
CREATE TABLE route_replica (
    route_id              UUID          PRIMARY KEY,
    player_id             UUID          NOT NULL,
    from_iata             VARCHAR(3),
    to_iata               VARCHAR(3),
    distance_km           BIGINT        NOT NULL CHECK (distance_km >= 0),
    status                VARCHAR(10)   NOT NULL CHECK (status IN ('ACTIVE', 'CLOSED')),
    -- From world-service, filled in the first time a player's request needs them (ADR 0011).
    from_runway_category  SMALLINT      CHECK (from_runway_category BETWEEN 1 AND 10),
    to_runway_category    SMALLINT      CHECK (to_runway_category BETWEEN 1 AND 10),
    CHECK (status = 'CLOSED' OR (from_iata IS NOT NULL AND to_iata IS NOT NULL)),
    CHECK ((from_runway_category IS NULL) = (to_runway_category IS NULL))
);

-- Cached clock settings of the World context (from world.GameWorldStarted), one row (id = 1).
CREATE TABLE game_clock (
    id              SMALLINT     PRIMARY KEY CHECK (id = 1),
    game_epoch      TIMESTAMPTZ  NOT NULL,
    started_at      TIMESTAMPTZ  NOT NULL,
    speed           INT          NOT NULL CHECK (speed >= 1),
    world_event_at  TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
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
