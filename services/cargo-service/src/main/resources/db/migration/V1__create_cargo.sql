-- Cargo context, schema "cargo" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0044-cargo-context.md, round 13 brief Part 1. No version columns: locking is pessimistic
-- (ADR 0001, ADR 0019). Money is whole CASH units (BIGINT); game days are DATEs (UTC date of game time).

-- One cargo market per route of the Network context, with the route's terms. A route closed before it was seen
-- opened leaves a tombstone (CLOSED, no airports, no rate). Inserted with INSERT ... ON CONFLICT DO NOTHING;
-- rate_changed_at and status change under the row lock.
CREATE TABLE cargo_route (
    route_id          UUID         PRIMARY KEY,
    player_id         UUID         NOT NULL,
    from_iata         VARCHAR(3),
    to_iata           VARCHAR(3),
    distance_km       BIGINT       NOT NULL CHECK (distance_km >= 0),
    from_market_size  INT          NOT NULL CHECK (from_market_size BETWEEN 1 AND 10),
    to_market_size    INT          NOT NULL CHECK (to_market_size BETWEEN 1 AND 10),
    status            VARCHAR(10)  NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    rate_changed_at   TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ  NOT NULL,
    CHECK ((from_iata IS NULL) = (to_iata IS NULL)),
    CHECK (status = 'CLOSED' OR from_iata IS NOT NULL)
);
CREATE INDEX ix_cargo_route_player ON cargo_route (player_id) WHERE status = 'OPEN';

-- The rate in force from each game day (children of cargo_route, only added, under its row lock).
CREATE TABLE cargo_rate_history (
    route_id                 UUID    NOT NULL REFERENCES cargo_route (route_id),
    effective_from_game_day  DATE    NOT NULL,
    rate                     BIGINT  NOT NULL CHECK (rate > 0),
    PRIMARY KEY (route_id, effective_from_game_day)
);

-- Replica of the freighters' assignments: one segment per assignment, in game time. At most one open segment per
-- aircraft; changed under advisory xact lock cargo.aircraft:<aircraftId>. No foreign key to cargo_route: the two
-- come from different topics in any order.
CREATE TABLE freighter_segment (
    segment_id          UUID         PRIMARY KEY,
    aircraft_id         UUID         NOT NULL,
    route_id            UUID         NOT NULL,
    player_id           UUID         NOT NULL,
    cargo_tonnes        INT          NOT NULL CHECK (cargo_tonnes > 0),
    departures          INT[]        NOT NULL,
    round_trip_minutes  INT          CHECK (round_trip_minutes > 0),
    from_game           TIMESTAMPTZ  NOT NULL,
    to_game             TIMESTAMPTZ,
    CHECK (to_game IS NULL OR to_game >= from_game)
);
CREATE UNIQUE INDEX ux_freighter_segment_open ON freighter_segment (aircraft_id) WHERE to_game IS NULL;
CREATE INDEX ix_freighter_segment_player ON freighter_segment (player_id, from_game);
CREATE INDEX ix_freighter_segment_route_open ON freighter_segment (route_id) WHERE to_game IS NULL;

-- What research has opened: ref CARGO (the player may use cargo) or <SERVICE_ID>:PREMIUM / <SERVICE_ID>:BUDGET.
CREATE TABLE cargo_unlock (
    player_id     UUID          NOT NULL,
    ref           VARCHAR(100)  NOT NULL,
    research_id   VARCHAR(100)  NOT NULL,
    completed_at  TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (player_id, ref)
);

-- The lock row of a player's six cargo services; the first one is created under advisory xact lock
-- cargo.services:<playerId>.
CREATE TABLE cargo_services (
    player_id   UUID         PRIMARY KEY,
    updated_at  TIMESTAMPTZ  NOT NULL
);

-- Each service's setting from a game day on (only added, under the cargo_services row lock). No row: 0.
CREATE TABLE cargo_service_setting (
    player_id                UUID         NOT NULL REFERENCES cargo_services (player_id),
    service_id               VARCHAR(40)  NOT NULL,
    effective_from_game_day  DATE         NOT NULL,
    setting                  INT          NOT NULL CHECK (setting BETWEEN -2 AND 2),
    changed_at_game          TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, service_id, effective_from_game_day)
);

-- The settlement job's work row per player, created when research opens cargo: the next game day to settle.
CREATE TABLE cargo_cursor (
    player_id      UUID         PRIMARY KEY,
    next_game_day  DATE         NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_cargo_cursor_due ON cargo_cursor (next_game_day, player_id);

-- One cargo result per player and game day (the primary key is the backstop against settling twice). request_id is
-- the wallet request id of the cargo.revenue credit or the cargo.loss debit.
CREATE TABLE cargo_day (
    player_id     UUID         NOT NULL REFERENCES cargo_cursor (player_id),
    game_day      DATE         NOT NULL,
    tonnes        BIGINT       NOT NULL CHECK (tonnes >= 0),
    revenue       BIGINT       NOT NULL CHECK (revenue >= 0),
    flight_costs  BIGINT       NOT NULL CHECK (flight_costs >= 0),
    service_cost  BIGINT       NOT NULL CHECK (service_cost >= 0),
    net           BIGINT       NOT NULL,
    status        VARCHAR(10)  NOT NULL CHECK (status IN ('PENDING', 'SETTLED', 'UNPAID')),
    request_id    UUID         NOT NULL UNIQUE,
    updated_at    TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, game_day),
    CHECK (net = revenue - flight_costs - service_cost),
    CHECK (net <> 0 OR status = 'SETTLED'),
    CHECK (status <> 'UNPAID' OR net < 0)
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
