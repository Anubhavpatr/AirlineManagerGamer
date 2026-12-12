-- Research context, schema "research" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0026-research-context.md, round 8 brief section A. No version columns: locking is
-- pessimistic (ADR 0001, ADR 0019). Research dollars (R$) are the wallet's RESEARCH_POINTS, whole
-- units (BIGINT). Durations are real time, in seconds. Game days are DATE (UTC game calendar).

-- Reference data: the research tree (names and numbers ours, see ADR 0026). Read-only.
-- An item is AVAILABLE when every research_prerequisite row of it is DONE and, if general_level is
-- set, at least general_count non-bonus GENERAL items of that level are DONE.
CREATE TABLE research_item (
    research_id       VARCHAR(40)   PRIMARY KEY,
    track             VARCHAR(10)   NOT NULL CHECK (track IN ('GENERAL', 'AIRCRAFT')),
    level             SMALLINT      NOT NULL CHECK (level BETWEEN 1 AND 4),
    kind              VARCHAR(10)   NOT NULL CHECK (kind IN ('BANK', 'LAB', 'TEAM', 'OFFICE', 'CARGO', 'BONUS', 'AIRCRAFT')),
    name              VARCHAR(100)  NOT NULL,
    cost              BIGINT        NOT NULL CHECK (cost >= 0),
    duration_seconds  INT           NOT NULL CHECK (duration_seconds > 0),
    general_level     SMALLINT      CHECK (general_level BETWEEN 1 AND 4),
    general_count     SMALLINT      CHECK (general_count >= 1),
    effect_kind       VARCHAR(40)   NOT NULL,
    effect_ref        VARCHAR(40),
    effect_value      BIGINT,
    sort_order        INT           NOT NULL UNIQUE,
    CHECK ((general_level IS NULL) = (general_count IS NULL)),
    CHECK ((track = 'AIRCRAFT') = (kind = 'AIRCRAFT'))
);

CREATE TABLE research_prerequisite (
    research_id      VARCHAR(40)  NOT NULL REFERENCES research_item (research_id),
    prerequisite_id  VARCHAR(40)  NOT NULL REFERENCES research_item (research_id),
    PRIMARY KEY (research_id, prerequisite_id),
    CHECK (research_id <> prerequisite_id)
);

-- General track. One line per item:
-- (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count, effect_kind, effect_ref, effect_value, sort_order)
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('GEN-BANK-1',   'GENERAL', 1, 'BANK',   'Harbour Bank partnership',     600000,   300, NULL, NULL, 'BANK_UNLOCK',                 'HARBOUR',   NULL, 101),
('GEN-LAB-1',    'GENERAL', 1, 'LAB',    'Research laboratory I',        500000,   300, NULL, NULL, 'LAB_LEVEL',                   NULL,        1,    102),
('GEN-TEAM-1',   'GENERAL', 1, 'TEAM',   'Marketing teams I',            300000,   300, NULL, NULL, 'AUDIT_DISCOUNT_PERCENT',      NULL,        10,   103),
('GEN-OFFICE-1', 'GENERAL', 1, 'OFFICE', 'Marketing offices I',          300000,   300, NULL, NULL, 'SIMULATION_DISCOUNT_PERCENT', NULL,        15,   104),
('GEN-CARGO-1',  'GENERAL', 1, 'CARGO',  'Cargo option',                 800000,   600, NULL, NULL, 'CARGO_UNLOCKED',              NULL,        NULL, 105),
('GEN-BONUS-1',  'GENERAL', 1, 'BONUS',  'Level 1 bonus',                0,        60,  NULL, NULL, 'CHARACTERISTIC_POINTS',       NULL,        50,   106),
('GEN-BANK-2',   'GENERAL', 2, 'BANK',   'Northline Bank partnership',   1500000,  1200, 1,   3,    'BANK_UNLOCK',                 'NORTHLINE', NULL, 201),
('GEN-LAB-2',    'GENERAL', 2, 'LAB',    'Research laboratory II',       1200000,  1200, 1,   3,    'LAB_LEVEL',                   NULL,        2,    202),
('GEN-TEAM-2',   'GENERAL', 2, 'TEAM',   'Marketing teams II',           900000,   1200, 1,   3,    'AUDIT_DISCOUNT_PERCENT',      NULL,        20,   203),
('GEN-OFFICE-2', 'GENERAL', 2, 'OFFICE', 'Marketing offices II',         900000,   1200, 1,   3,    'SIMULATION_DISCOUNT_PERCENT', NULL,        30,   204),
('GEN-BONUS-2',  'GENERAL', 2, 'BONUS',  'Level 2 bonus',                0,        60,  1,    3,    'CHARACTERISTIC_POINTS',       NULL,        100,  205),
('GEN-BANK-3',   'GENERAL', 3, 'BANK',   'Summit Bank partnership',      4000000,  3600, 2,   3,    'BANK_UNLOCK',                 'SUMMIT',    NULL, 301),
('GEN-LAB-3',    'GENERAL', 3, 'LAB',    'Research laboratory III',      3000000,  3600, 2,   3,    'LAB_LEVEL',                   NULL,        3,    302),
('GEN-TEAM-3',   'GENERAL', 3, 'TEAM',   'Marketing teams III',          2500000,  3600, 2,   3,    'AUDIT_DISCOUNT_PERCENT',      NULL,        30,   303),
('GEN-OFFICE-3', 'GENERAL', 3, 'OFFICE', 'Marketing offices III',        2500000,  3600, 2,   3,    'SIMULATION_DISCOUNT_PERCENT', NULL,        45,   304),
('GEN-BONUS-3',  'GENERAL', 3, 'BONUS',  'Level 3 bonus',                0,        60,  2,    3,    'CHARACTERISTIC_POINTS',       NULL,        150,  305),
('GEN-BANK-4',   'GENERAL', 4, 'BANK',   'Atlas Bank partnership',       10000000, 10800, 3,  3,    'BANK_UNLOCK',                 'ATLAS',     NULL, 401),
('GEN-LAB-4',    'GENERAL', 4, 'LAB',    'Research laboratory IV',       8000000,  10800, 3,  3,    'LAB_LEVEL',                   NULL,        4,    402),
('GEN-TEAM-4',   'GENERAL', 4, 'TEAM',   'Marketing teams IV',           7000000,  10800, 3,  3,    'AUDIT_DISCOUNT_PERCENT',      NULL,        40,   403),
('GEN-OFFICE-4', 'GENERAL', 4, 'OFFICE', 'Marketing offices IV',         7000000,  10800, 3,  3,    'SIMULATION_DISCOUNT_PERCENT', NULL,        60,   404),
('GEN-BONUS-4',  'GENERAL', 4, 'BONUS',  'Level 4 bonus',                0,        60,  3,    3,    'CHARACTERISTIC_POINTS',       NULL,        200,  405);

-- Aircraft track: cost = floor(price x 0.25) of the fleet catalogue price (fleet V2); duration by
-- runway category (5, 6: 15 min; 7: 30; 8: 60; 9: 120; 10: 180); level = the general level the
-- category needs (8: any level 2 item, 9: level 3, 10: level 4).
-- WEST (Kestrel, Aerolis): AL-140 -> AL-330. EAST (Meridian, Norrsky):
-- MR-170 -> MR-200 -> NS-230 -> NS-260 -> MR-300 -> NS-400 -> MR-500.
INSERT INTO research_item (research_id, track, level, kind, name, cost, duration_seconds, general_level, general_count,
                           effect_kind, effect_ref, effect_value, sort_order) VALUES
('AIR-AL-140', 'AIRCRAFT', 1, 'AIRCRAFT', 'Aerolis Swift 140',   900000,  900,   NULL, NULL, 'AIRCRAFT_UNLOCK', 'AL-140', NULL, 501),
('AIR-AL-330', 'AIRCRAFT', 3, 'AIRCRAFT', 'Aerolis Horizon 330', 4125000, 7200,  3,    1,    'AIRCRAFT_UNLOCK', 'AL-330', NULL, 502),
('AIR-MR-170', 'AIRCRAFT', 1, 'AIRCRAFT', 'Meridian M170',       1200000, 900,   NULL, NULL, 'AIRCRAFT_UNLOCK', 'MR-170', NULL, 601),
('AIR-MR-200', 'AIRCRAFT', 1, 'AIRCRAFT', 'Meridian M200',       1475000, 1800,  NULL, NULL, 'AIRCRAFT_UNLOCK', 'MR-200', NULL, 602),
('AIR-NS-230', 'AIRCRAFT', 1, 'AIRCRAFT', 'Norrsky Fjord 230',   1800000, 1800,  NULL, NULL, 'AIRCRAFT_UNLOCK', 'NS-230', NULL, 603),
('AIR-NS-260', 'AIRCRAFT', 2, 'AIRCRAFT', 'Norrsky Fjord 260',   2375000, 3600,  2,    1,    'AIRCRAFT_UNLOCK', 'NS-260', NULL, 604),
('AIR-MR-300', 'AIRCRAFT', 2, 'AIRCRAFT', 'Meridian M300',       3250000, 3600,  2,    1,    'AIRCRAFT_UNLOCK', 'MR-300', NULL, 605),
('AIR-NS-400', 'AIRCRAFT', 3, 'AIRCRAFT', 'Norrsky Aurora 400',  5250000, 7200,  3,    1,    'AIRCRAFT_UNLOCK', 'NS-400', NULL, 606),
('AIR-MR-500', 'AIRCRAFT', 4, 'AIRCRAFT', 'Meridian M500',       7250000, 10800, 4,    1,    'AIRCRAFT_UNLOCK', 'MR-500', NULL, 607);

-- Prerequisites: chains of one kind, every other item of the level for a bonus, the previous model
-- of the branch for an aircraft.
INSERT INTO research_prerequisite (research_id, prerequisite_id) VALUES
('GEN-BONUS-1', 'GEN-BANK-1'), ('GEN-BONUS-1', 'GEN-LAB-1'), ('GEN-BONUS-1', 'GEN-TEAM-1'),
('GEN-BONUS-1', 'GEN-OFFICE-1'), ('GEN-BONUS-1', 'GEN-CARGO-1'),
('GEN-BANK-2', 'GEN-BANK-1'), ('GEN-LAB-2', 'GEN-LAB-1'), ('GEN-TEAM-2', 'GEN-TEAM-1'), ('GEN-OFFICE-2', 'GEN-OFFICE-1'),
('GEN-BONUS-2', 'GEN-BANK-2'), ('GEN-BONUS-2', 'GEN-LAB-2'), ('GEN-BONUS-2', 'GEN-TEAM-2'), ('GEN-BONUS-2', 'GEN-OFFICE-2'),
('GEN-BANK-3', 'GEN-BANK-2'), ('GEN-LAB-3', 'GEN-LAB-2'), ('GEN-TEAM-3', 'GEN-TEAM-2'), ('GEN-OFFICE-3', 'GEN-OFFICE-2'),
('GEN-BONUS-3', 'GEN-BANK-3'), ('GEN-BONUS-3', 'GEN-LAB-3'), ('GEN-BONUS-3', 'GEN-TEAM-3'), ('GEN-BONUS-3', 'GEN-OFFICE-3'),
('GEN-BANK-4', 'GEN-BANK-3'), ('GEN-LAB-4', 'GEN-LAB-3'), ('GEN-TEAM-4', 'GEN-TEAM-3'), ('GEN-OFFICE-4', 'GEN-OFFICE-3'),
('GEN-BONUS-4', 'GEN-BANK-4'), ('GEN-BONUS-4', 'GEN-LAB-4'), ('GEN-BONUS-4', 'GEN-TEAM-4'), ('GEN-BONUS-4', 'GEN-OFFICE-4'),
('AIR-AL-330', 'AIR-AL-140'),
('AIR-MR-200', 'AIR-MR-170'), ('AIR-NS-230', 'AIR-MR-200'), ('AIR-NS-260', 'AIR-NS-230'), ('AIR-MR-300', 'AIR-NS-260'),
('AIR-NS-400', 'AIR-MR-300'), ('AIR-MR-500', 'AIR-NS-400');

-- PlayerResearch aggregate: the root row, opened by player.PlayerCreated (or lazily by the first
-- start or Lab request) under the advisory xact lock research.cursor:<playerId>.
CREATE TABLE player_research (
    player_id   UUID         PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL
);

-- Child of player_research: items that are PAYMENT_PENDING, IN_PROGRESS or DONE (LOCKED and
-- AVAILABLE are derived). Written only under the player_research row lock.
CREATE TABLE research_progress (
    player_id             UUID          NOT NULL REFERENCES player_research (player_id),
    research_id           VARCHAR(40)   NOT NULL REFERENCES research_item (research_id),
    status                VARCHAR(20)   NOT NULL CHECK (status IN ('PAYMENT_PENDING', 'IN_PROGRESS', 'DONE')),
    cost                  BIGINT        NOT NULL CHECK (cost >= 0),
    request_id            UUID,                                   -- the debit of this attempt; null when free
    requested_at          TIMESTAMPTZ   NOT NULL,
    started_at            TIMESTAMPTZ,
    completes_at          TIMESTAMPTZ,
    completed_at          TIMESTAMPTZ,
    PRIMARY KEY (player_id, research_id),
    CHECK ((status = 'PAYMENT_PENDING') = (started_at IS NULL)),
    CHECK ((started_at IS NULL) = (completes_at IS NULL)),
    CHECK ((status = 'DONE') = (completed_at IS NOT NULL)),
    CHECK (status <> 'PAYMENT_PENDING' OR request_id IS NOT NULL)
);
-- At most one active research per player (backstop for the player row lock).
CREATE UNIQUE INDEX ux_research_progress_active ON research_progress (player_id)
    WHERE status IN ('PAYMENT_PENDING', 'IN_PROGRESS');
CREATE INDEX ix_research_progress_due ON research_progress (completes_at) WHERE status = 'IN_PROGRESS';
CREATE INDEX ix_research_progress_pending ON research_progress (requested_at) WHERE status = 'PAYMENT_PENDING';

-- Child of player_research: every R$ debit asked for a research, kept so that a late answer to any
-- attempt is matched (and refunded once).
CREATE TABLE research_payment (
    request_id         UUID          PRIMARY KEY,
    player_id          UUID          NOT NULL REFERENCES player_research (player_id),
    research_id        VARCHAR(40)   NOT NULL REFERENCES research_item (research_id),
    attempt            INT           NOT NULL CHECK (attempt >= 1),
    amount             BIGINT        NOT NULL CHECK (amount > 0),
    status             VARCHAR(10)   NOT NULL CHECK (status IN ('PENDING', 'PAID', 'REJECTED', 'TIMED_OUT')),
    requested_at       TIMESTAMPTZ   NOT NULL,
    resolved_at        TIMESTAMPTZ,
    refund_request_id  UUID,
    UNIQUE (player_id, research_id, attempt),
    CHECK ((status = 'PENDING') = (resolved_at IS NULL)),
    CHECK (refund_request_id IS NULL OR status = 'TIMED_OUT')
);
CREATE INDEX ix_research_payment_player ON research_payment (player_id);

-- Daily budget work rows (job research.budget). Inserted with the profile, under the same advisory
-- xact lock research.cursor:<playerId>. NULL = no day credited yet.
CREATE TABLE research_cursor (
    player_id               UUID   PRIMARY KEY,
    last_credited_game_day  DATE
);
CREATE INDEX ix_research_cursor_due ON research_cursor (last_credited_game_day, player_id);

-- LabConversion aggregate: R$ debit, then CASH credit (saga with the wallet).
CREATE TABLE lab_conversion (
    conversion_id      UUID          PRIMARY KEY,
    player_id          UUID          NOT NULL,
    game_day           DATE          NOT NULL,
    rp                 BIGINT        NOT NULL CHECK (rp > 0),
    rate_per_mille     INT           NOT NULL CHECK (rate_per_mille BETWEEN 500 AND 1000),
    cash               BIGINT        NOT NULL CHECK (cash >= 0),
    status             VARCHAR(20)   NOT NULL CHECK (status IN ('PAYMENT_PENDING', 'CREDIT_PENDING', 'COMPLETED', 'CANCELLED')),
    debit_request_id   UUID          NOT NULL UNIQUE,
    credit_request_id  UUID          NOT NULL UNIQUE,
    refund_request_id  UUID,
    cancel_reason      VARCHAR(100),
    requested_at       TIMESTAMPTZ   NOT NULL,
    completed_at       TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL)),
    CHECK (refund_request_id IS NULL OR status = 'CANCELLED')
);
-- One live conversion per player and game day (backstop for the advisory lock research.lab:<playerId>).
CREATE UNIQUE INDEX ux_lab_conversion_day ON lab_conversion (player_id, game_day) WHERE status <> 'CANCELLED';
CREATE INDEX ix_lab_conversion_pending ON lab_conversion (requested_at, conversion_id) WHERE status = 'PAYMENT_PENDING';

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
