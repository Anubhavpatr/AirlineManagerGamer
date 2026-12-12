-- Operations context, schema "operations" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0017-operations-context.md, round 7 brief section B. No version columns: locking is
-- pessimistic (ADR 0001, ADR 0019). Money is whole CASH units (BIGINT). Game days are DATE (UTC game
-- calendar), game instants TIMESTAMPTZ.

-- RouteMarket aggregate: one per route seen in network.RouteOpened (or a tombstone from RouteClosed).
CREATE TABLE route_market (
    route_id          UUID          PRIMARY KEY,
    player_id         UUID          NOT NULL,
    hub_id            UUID,                                     -- null for routes from before hubs, and tombstones
    from_iata         VARCHAR(3),                               -- null only for a tombstone
    to_iata           VARCHAR(3),
    distance_km       BIGINT        NOT NULL CHECK (distance_km >= 0),
    from_size         SMALLINT      NOT NULL CHECK (from_size BETWEEN 1 AND 10),
    to_size           SMALLINT      NOT NULL CHECK (to_size BETWEEN 1 AND 10),
    economy_fare      BIGINT        CHECK (economy_fare > 0),   -- current fares (null only for a tombstone)
    business_fare     BIGINT        CHECK (business_fare > 0),
    first_fare        BIGINT        CHECK (first_fare > 0),
    opened_at_game    TIMESTAMPTZ,                              -- null only for a tombstone
    fares_changed_at  TIMESTAMPTZ,                              -- game instant of the last change, null if never
    status            VARCHAR(10)   NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    closed_at_game    TIMESTAMPTZ,
    CHECK (status = 'CLOSED' OR (from_iata IS NOT NULL AND to_iata IS NOT NULL AND opened_at_game IS NOT NULL
                                 AND economy_fare IS NOT NULL)),
    CHECK ((economy_fare IS NULL) = (business_fare IS NULL) AND (economy_fare IS NULL) = (first_fare IS NULL)),
    CHECK ((status = 'CLOSED') = (closed_at_game IS NOT NULL))
);
CREATE INDEX ix_route_market_player ON route_market (player_id, status);

-- Fares of a route by the game day they apply from (child of route_market, written under its row lock).
CREATE TABLE fares_history (
    route_id                 UUID     NOT NULL REFERENCES route_market (route_id),
    effective_from_game_day  DATE     NOT NULL,
    economy                  BIGINT   NOT NULL CHECK (economy > 0),
    business                 BIGINT   NOT NULL CHECK (business > 0),
    first                    BIGINT   NOT NULL CHECK (first > 0),
    PRIMARY KEY (route_id, effective_from_game_day)
);

-- Replica of fleet assignments: one row per assignment segment, opened by fleet.AircraftAssigned and
-- closed by fleet.AircraftUnassigned (a reschedule is Unassigned then Assigned). Not an aggregate.
CREATE TABLE flown_aircraft (
    segment_id      UUID         PRIMARY KEY,
    aircraft_id     UUID         NOT NULL,
    route_id        UUID         NOT NULL,
    player_id       UUID         NOT NULL,
    economy_seats   INT          NOT NULL CHECK (economy_seats >= 0),
    business_seats  INT          NOT NULL CHECK (business_seats >= 0),
    first_seats     INT          NOT NULL CHECK (first_seats >= 0),
    cabin_units     INT          NOT NULL CHECK (cabin_units >= 0),
    cruise_kmh      INT          NOT NULL CHECK (cruise_kmh > 0),
    distance_km     BIGINT       NOT NULL CHECK (distance_km >= 0),
    departures      INT[]        NOT NULL,                      -- minutes of the week, 0..10079, Monday 00:00 = 0
    from_game       TIMESTAMPTZ  NOT NULL,                      -- game instant the segment starts (inclusive)
    to_game         TIMESTAMPTZ,                                -- game instant it ends (exclusive), null while open
    CHECK (to_game IS NULL OR to_game >= from_game)
);
-- At most one open segment per aircraft (backstop for the aircraft lock).
CREATE UNIQUE INDEX ux_flown_aircraft_open ON flown_aircraft (aircraft_id) WHERE to_game IS NULL;
CREATE INDEX ix_flown_aircraft_player ON flown_aircraft (player_id, from_game);
CREATE INDEX ix_flown_aircraft_route_open ON flown_aircraft (route_id) WHERE to_game IS NULL;

-- DailyResult aggregate: one per (player, game day). result_id = the deterministic wallet requestId.
CREATE TABLE daily_result (
    result_id     UUID          PRIMARY KEY,
    player_id     UUID          NOT NULL,
    game_day      DATE          NOT NULL,
    revenue       BIGINT        NOT NULL CHECK (revenue >= 0),
    costs         BIGINT        NOT NULL CHECK (costs >= 0),
    profit        BIGINT        NOT NULL,
    carried_loss  BIGINT        NOT NULL CHECK (carried_loss >= 0),
    status        VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'SETTLED', 'UNPAID')),
    computed_at   TIMESTAMPTZ   NOT NULL,
    resolved_at   TIMESTAMPTZ,
    CHECK (profit = revenue - costs),
    CHECK ((status = 'PENDING_PAYMENT') = (resolved_at IS NULL))
);
-- Exactly once per player and game day (backstop for the settlement cursor lock).
CREATE UNIQUE INDEX ux_daily_result_player_day ON daily_result (player_id, game_day);

CREATE TABLE route_day_line (
    result_id   UUID    NOT NULL REFERENCES daily_result (result_id),
    route_id    UUID    NOT NULL,
    passengers  BIGINT  NOT NULL CHECK (passengers >= 0),
    revenue     BIGINT  NOT NULL CHECK (revenue >= 0),
    costs       BIGINT  NOT NULL CHECK (costs >= 0),
    PRIMARY KEY (result_id, route_id)
);

-- Settlement work rows: the last settled game day of each player and the loss not yet taken into a
-- result. The first row is inserted under an advisory xact lock by the player's first RouteOpened.
CREATE TABLE settlement_cursor (
    player_id              UUID     PRIMARY KEY,
    last_settled_game_day  DATE     NOT NULL,
    carried_loss           BIGINT   NOT NULL DEFAULT 0 CHECK (carried_loss >= 0)
);
CREATE INDEX ix_settlement_cursor_due ON settlement_cursor (last_settled_game_day, player_id);

-- MarketStudy aggregate: a paid audit or simulation (saga with the wallet, like network's audits).
CREATE TABLE market_study (
    study_id           UUID          PRIMARY KEY,
    player_id          UUID          NOT NULL,
    kind               VARCHAR(12)   NOT NULL CHECK (kind IN ('AUDIT', 'SIMULATION')),
    route_id           UUID,                                     -- simulations
    from_iata          VARCHAR(3)    NOT NULL,
    to_iata            VARCHAR(3)    NOT NULL,
    distance_km        BIGINT        NOT NULL CHECK (distance_km >= 0),
    from_size          SMALLINT      NOT NULL CHECK (from_size BETWEEN 1 AND 10),
    to_size            SMALLINT      NOT NULL CHECK (to_size BETWEEN 1 AND 10),
    economy_fare       BIGINT        CHECK (economy_fare > 0),   -- simulated fares (simulations)
    business_fare      BIGINT        CHECK (business_fare > 0),
    first_fare         BIGINT        CHECK (first_fare > 0),
    cost               BIGINT        NOT NULL CHECK (cost > 0),
    debit_request_id   UUID          NOT NULL,
    status             VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'COMPLETED', 'CANCELLED')),
    cancel_reason      VARCHAR(100),
    refund_request_id  UUID,
    requested_at       TIMESTAMPTZ   NOT NULL,
    completed_at       TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    game_day           DATE,                                     -- game day the result was taken
    result             JSONB,
    CHECK ((kind = 'SIMULATION') = (route_id IS NOT NULL)),
    CHECK ((kind = 'SIMULATION') = (economy_fare IS NOT NULL)),
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK ((status = 'COMPLETED') = (result IS NOT NULL AND game_day IS NOT NULL)),
    CHECK (refund_request_id IS NULL OR status = 'CANCELLED')
);
CREATE UNIQUE INDEX ux_market_study_debit ON market_study (debit_request_id);
CREATE INDEX ix_market_study_player ON market_study (player_id, requested_at);
CREATE INDEX ix_market_study_pending ON market_study (requested_at, study_id) WHERE status = 'PENDING_PAYMENT';

-- Cached clock settings of the World context (from world.GameWorldStarted), one row (id = 1).
CREATE TABLE game_clock (
    id              SMALLINT     PRIMARY KEY CHECK (id = 1),
    game_epoch      TIMESTAMPTZ  NOT NULL,
    started_at      TIMESTAMPTZ  NOT NULL,
    speed           INT          NOT NULL CHECK (speed >= 1),
    world_event_at  TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
);

-- Transactional outbox in its final shape (ARCHITECTURE.md section 7, ADR 0018) and consumer inbox.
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
    last_error      TEXT,
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    locked_until    TIMESTAMPTZ,
    lock_token      UUID,
    dead_at         TIMESTAMPTZ,
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'DEAD'))
);
CREATE INDEX ix_outbox_due ON outbox_event (next_attempt_at, occurred_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_aggregate_pending ON outbox_event (aggregate_type, aggregate_id, occurred_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_published ON outbox_event (published_at) WHERE status = 'PUBLISHED';

CREATE TABLE processed_event (
    consumer      VARCHAR(100) NOT NULL,
    event_id      UUID         NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);

-- Leases for the scheduled jobs (ADR 0019, libs/job-lease).
CREATE TABLE job_lease (
    name         VARCHAR(100) PRIMARY KEY,
    locked_until TIMESTAMPTZ  NOT NULL,
    locked_by    VARCHAR(100) NOT NULL
);
