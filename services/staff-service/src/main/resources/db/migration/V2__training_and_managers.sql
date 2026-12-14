-- Round 12 (brief PART 1 T-a to T-e, ADR 0041): staff levels, training and managers. Schema "staff".
--
-- Levels of the permanent workers (decision D2): recruits, entry workers and professionals per training area
-- (GROUND, CABIN, COMMERCIAL, TECHNICAL; a domain constant, not a table) and managers. permanent_workers stays the
-- total. Round 10's permanent workers become recruits. The wages the daily payroll was computed with gain the
-- level wages (ours: entry 70, professional 85, manager 160).
ALTER TABLE workforce
    ADD COLUMN recruits                INT     NOT NULL DEFAULT 0 CHECK (recruits >= 0),
    ADD COLUMN entry_ground            INT     NOT NULL DEFAULT 0 CHECK (entry_ground >= 0),
    ADD COLUMN entry_cabin             INT     NOT NULL DEFAULT 0 CHECK (entry_cabin >= 0),
    ADD COLUMN entry_commercial        INT     NOT NULL DEFAULT 0 CHECK (entry_commercial >= 0),
    ADD COLUMN entry_technical         INT     NOT NULL DEFAULT 0 CHECK (entry_technical >= 0),
    ADD COLUMN professional_ground     INT     NOT NULL DEFAULT 0 CHECK (professional_ground >= 0),
    ADD COLUMN professional_cabin      INT     NOT NULL DEFAULT 0 CHECK (professional_cabin >= 0),
    ADD COLUMN professional_commercial INT     NOT NULL DEFAULT 0 CHECK (professional_commercial >= 0),
    ADD COLUMN professional_technical  INT     NOT NULL DEFAULT 0 CHECK (professional_technical >= 0),
    ADD COLUMN managers                INT     NOT NULL DEFAULT 0 CHECK (managers >= 0),
    ADD COLUMN entry_wage              BIGINT  NOT NULL DEFAULT 70 CHECK (entry_wage > 0),
    ADD COLUMN professional_wage       BIGINT  NOT NULL DEFAULT 85 CHECK (professional_wage > 0),
    ADD COLUMN manager_wage            BIGINT  NOT NULL DEFAULT 160 CHECK (manager_wage > 0);

UPDATE workforce SET recruits = permanent_workers;

ALTER TABLE workforce ADD CONSTRAINT ck_workforce_levels_add_up CHECK (permanent_workers = recruits
    + entry_ground + entry_cabin + entry_commercial + entry_technical
    + professional_ground + professional_cabin + professional_commercial + professional_technical + managers);

-- Trainings (children of the workforce, written only under its row lock: lock order workforce row, then the
-- training rows). request_id is the wallet request id of the staff.training debit; refund_request_id the
-- staff.refund credit (workers no longer eligible at payment, or a debit after the timeout).
CREATE TABLE training_request (
    request_id         UUID         PRIMARY KEY,
    player_id          UUID         NOT NULL REFERENCES workforce (player_id),
    area               VARCHAR(12)  NOT NULL CHECK (area IN ('GROUND', 'CABIN', 'COMMERCIAL', 'TECHNICAL')),
    step               VARCHAR(12)  NOT NULL CHECK (step IN ('ENTRY', 'PROFESSIONAL', 'MANAGER')),
    workers            INT          NOT NULL CHECK (workers BETWEEN 1 AND 1000),
    cost               BIGINT       NOT NULL CHECK (cost > 0),
    status             VARCHAR(20)  NOT NULL CHECK (status IN ('PAYMENT_PENDING', 'TRAINED', 'REJECTED', 'TIMED_OUT')),
    requested_at       TIMESTAMPTZ  NOT NULL,
    resolved_at        TIMESTAMPTZ,
    trained            INT          NOT NULL DEFAULT 0 CHECK (trained >= 0 AND trained <= workers),
    refund_request_id  UUID         UNIQUE,
    refunded           BIGINT       NOT NULL DEFAULT 0 CHECK (refunded >= 0 AND refunded <= cost),
    CHECK ((status = 'PAYMENT_PENDING') = (resolved_at IS NULL)),
    CHECK (status = 'TRAINED' OR trained = 0),
    CHECK ((refund_request_id IS NULL) = (refunded = 0))
);
-- One training waiting for the wallet per player (backstop of staff.training_pending).
CREATE UNIQUE INDEX ux_training_request_one_pending ON training_request (player_id) WHERE status = 'PAYMENT_PENDING';
-- The second claim of the staff.hiring-timeout job (overdue trainings).
CREATE INDEX ix_training_request_pending ON training_request (requested_at) WHERE status = 'PAYMENT_PENDING';
CREATE INDEX ix_training_request_player ON training_request (player_id, requested_at);
