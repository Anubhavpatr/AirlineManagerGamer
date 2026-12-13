-- Progression context, schema "progression" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0030-progression-context.md, round 9 brief section A. No version columns: locking is
-- pessimistic (ADR 0001, ADR 0019). Money is whole CASH units (BIGINT); game days are DATEs (UTC date
-- of game time).

-- A player's standing: current stars (NULL before the first recorded day) and the first day ever
-- recorded (a ranking tie-break). First insert under advisory xact lock progression.standing:<playerId>.
CREATE TABLE standing (
    player_id   UUID         PRIMARY KEY,
    stars       SMALLINT     CHECK (stars BETWEEN 0 AND 10),
    first_day   DATE,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CHECK ((stars IS NULL) = (first_day IS NULL))
);

-- The recorded days of a standing, at most 14 per player (the aggregate trims). structural: the result
-- event carried structuralProfit (round 9) rather than a value derived from profit or -amount.
CREATE TABLE standing_day (
    player_id          UUID     NOT NULL REFERENCES standing (player_id),
    game_day           DATE     NOT NULL,
    structural_profit  BIGINT   NOT NULL,
    structural         BOOLEAN  NOT NULL,
    PRIMARY KEY (player_id, game_day)
);
CREATE INDEX ix_standing_day_day ON standing_day (game_day, player_id);

-- The ranking job's cursor, one row (id = 1): the newest snapshot day built (NULL before the first).
CREATE TABLE ranking_cursor (
    id          SMALLINT     PRIMARY KEY CHECK (id = 1),
    last_built  DATE,
    updated_at  TIMESTAMPTZ  NOT NULL
);
INSERT INTO ranking_cursor (id, last_built, updated_at) VALUES (1, NULL, now());

-- One snapshot per game day (the primary key is the backstop against a second build).
CREATE TABLE ranking_snapshot (
    game_day  DATE         PRIMARY KEY,
    players   INT          NOT NULL CHECK (players >= 0),
    built_at  TIMESTAMPTZ  NOT NULL
);

-- The lines of a snapshot; published = RankRecorded written to the outbox (rank-publish job).
CREATE TABLE ranking_entry (
    game_day           DATE         NOT NULL REFERENCES ranking_snapshot (game_day),
    player_id          UUID         NOT NULL,
    position           INT          NOT NULL CHECK (position >= 1),
    previous_position  INT          CHECK (previous_position >= 1),
    seven_day_average  BIGINT       NOT NULL,
    stars              SMALLINT     NOT NULL CHECK (stars BETWEEN 0 AND 10),
    tier               VARCHAR(12)  NOT NULL CHECK (tier IN ('NONE', 'REGIONAL', 'CONTINENTAL', 'GLOBAL')),
    published          BOOLEAN      NOT NULL DEFAULT FALSE,
    PRIMARY KEY (game_day, player_id),
    UNIQUE (game_day, position)
);
CREATE INDEX ix_ranking_entry_unpublished ON ranking_entry (game_day, position) WHERE NOT published;
CREATE INDEX ix_ranking_entry_tier ON ranking_entry (game_day, tier, position);

-- Display names from player.PlayerCreated / PlayerProfileUpdated (newest event wins).
CREATE TABLE player_name (
    player_id     UUID          PRIMARY KEY,
    display_name  VARCHAR(100)  NOT NULL,
    event_at      TIMESTAMPTZ   NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL
);

-- Characteristic points: the unallocated pool and the points allocated per characteristic (0..300, steps
-- of 10). First insert under advisory xact lock progression.points:<playerId>.
CREATE TABLE characteristic_points (
    player_id           UUID         PRIMARY KEY,
    unallocated         BIGINT       NOT NULL CHECK (unallocated >= 0),
    value_for_money     SMALLINT     NOT NULL DEFAULT 0 CHECK (value_for_money BETWEEN 0 AND 300),
    comfort             SMALLINT     NOT NULL DEFAULT 0 CHECK (comfort BETWEEN 0 AND 300),
    reliability         SMALLINT     NOT NULL DEFAULT 0 CHECK (reliability BETWEEN 0 AND 300),
    onboard_experience  SMALLINT     NOT NULL DEFAULT 0 CHECK (onboard_experience BETWEEN 0 AND 300),
    extras              SMALLINT     NOT NULL DEFAULT 0 CHECK (extras BETWEEN 0 AND 300),
    updated_at          TIMESTAMPTZ  NOT NULL
);

-- One grant per completed research (a research never pays twice).
CREATE TABLE characteristic_grant (
    player_id    UUID          NOT NULL,
    research_id  VARCHAR(100)  NOT NULL,
    points       BIGINT        NOT NULL CHECK (points > 0),
    granted_at   TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (player_id, research_id)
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
