-- Staff context, schema "staff" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0035-staff-context.md, round 10 brief Part 2 section A. No version columns: locking is pessimistic
-- (ADR 0001, ADR 0019). Money is whole CASH units (BIGINT); game days are DATEs (UTC date of game time).

-- A player's workforce: jobs per asset kind, permanent staff and the stored daily payroll (computed with the
-- wages stored next to it). Agency and idle workers are derived. First insert under advisory xact lock
-- staff.workforce:<playerId>, later changes under the row lock.
CREATE TABLE workforce (
    player_id          UUID         PRIMARY KEY,
    hub_jobs           INT          NOT NULL CHECK (hub_jobs >= 0),
    route_jobs         INT          NOT NULL CHECK (route_jobs >= 0),
    aircraft_jobs      INT          NOT NULL CHECK (aircraft_jobs >= 0),
    permanent_workers  INT          NOT NULL CHECK (permanent_workers >= 0),
    agency_wage        BIGINT       NOT NULL CHECK (agency_wage > 0),
    permanent_wage     BIGINT       NOT NULL CHECK (permanent_wage > 0),
    hiring_cost        BIGINT       NOT NULL CHECK (hiring_cost > 0),
    daily_payroll      BIGINT       NOT NULL CHECK (daily_payroll >= 0),
    updated_at         TIMESTAMPTZ  NOT NULL
);

-- Hirings (children of the workforce, written only under its row lock). request_id is the wallet request id
-- of the staff.hiring debit; refund_request_id the staff.refund credit (excess beyond the jobs, or a late
-- debit after the timeout).
CREATE TABLE hiring_request (
    request_id         UUID         PRIMARY KEY,
    player_id          UUID         NOT NULL REFERENCES workforce (player_id),
    workers            INT          NOT NULL CHECK (workers >= 1),
    cost               BIGINT       NOT NULL CHECK (cost > 0),
    status             VARCHAR(20)  NOT NULL CHECK (status IN ('PAYMENT_PENDING', 'HIRED', 'REJECTED', 'TIMED_OUT')),
    requested_at       TIMESTAMPTZ  NOT NULL,
    resolved_at        TIMESTAMPTZ,
    hired              INT          NOT NULL DEFAULT 0 CHECK (hired >= 0 AND hired <= workers),
    refund_request_id  UUID         UNIQUE,
    refunded           BIGINT       NOT NULL DEFAULT 0 CHECK (refunded >= 0 AND refunded <= cost),
    CHECK ((status = 'PAYMENT_PENDING') = (resolved_at IS NULL)),
    CHECK (status = 'HIRED' OR hired = 0),
    CHECK ((refund_request_id IS NULL) = (refunded = 0))
);
-- One hiring waiting for the wallet per player (backstop of staff.hiring_pending).
CREATE UNIQUE INDEX ux_hiring_request_one_pending ON hiring_request (player_id) WHERE status = 'PAYMENT_PENDING';
-- The hiring timeout claim.
CREATE INDEX ix_hiring_request_pending ON hiring_request (requested_at) WHERE status = 'PAYMENT_PENDING';
CREATE INDEX ix_hiring_request_player ON hiring_request (player_id, requested_at);

-- Replica of the player's hubs, routes and aircraft with the jobs each brings. A closed route or sold
-- aircraft stays as a tombstone (removed = TRUE), so a late open is ignored. Inserted with
-- INSERT ... ON CONFLICT DO NOTHING; removed under the row lock.
CREATE TABLE staffed_asset (
    kind        VARCHAR(10)   NOT NULL CHECK (kind IN ('HUB', 'ROUTE', 'AIRCRAFT')),
    asset_id    VARCHAR(100)  NOT NULL,
    player_id   UUID          NOT NULL,
    jobs        INT           NOT NULL CHECK (jobs >= 0),
    removed     BOOLEAN       NOT NULL DEFAULT FALSE,
    changed_at  TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (kind, asset_id)
);
CREATE INDEX ix_staffed_asset_player ON staffed_asset (player_id);

-- The payroll job's cursor per player (created with the workforce): the last game day paid (NULL: none yet,
-- the first day paid is the last complete day) and the amount carried from refused days.
CREATE TABLE payroll_cursor (
    player_id           UUID         PRIMARY KEY,
    last_paid_game_day  DATE,
    carried_unpaid      BIGINT       NOT NULL DEFAULT 0 CHECK (carried_unpaid >= 0),
    updated_at          TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_payroll_cursor_due ON payroll_cursor (last_paid_game_day, player_id);

-- One staff.payroll debit per player and game day (the primary key is the backstop against paying twice).
CREATE TABLE payroll_day (
    player_id     UUID         NOT NULL REFERENCES payroll_cursor (player_id),
    game_day      DATE         NOT NULL,
    request_id    UUID         NOT NULL UNIQUE,
    amount        BIGINT       NOT NULL CHECK (amount > 0),
    status        VARCHAR(10)  NOT NULL CHECK (status IN ('PENDING', 'PAID', 'REJECTED')),
    requested_at  TIMESTAMPTZ  NOT NULL,
    resolved_at   TIMESTAMPTZ,
    PRIMARY KEY (player_id, game_day),
    CHECK ((status = 'PENDING') = (resolved_at IS NULL))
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
