-- Banking context, schema "banking" (created by Flyway via spring.flyway.schemas).
-- docs/adr/0027-banking-context.md, round 8 brief section B. No version columns: locking is
-- pessimistic (ADR 0001, ADR 0019). Money is whole CASH units (BIGINT); rates are basis points
-- (1 % = 100 bp). Loan due dates are game instants (TIMESTAMPTZ of game time); request and answer
-- times are real instants.

-- Banks: reference data, read-only, no events. Numbers and names are ours (brief section B).
CREATE TABLE bank (
    bank_id             VARCHAR(20)   PRIMARY KEY CHECK (bank_id ~ '^[A-Z]{2,20}$'),
    name                VARCHAR(100)  NOT NULL,
    unlock_research_id  VARCHAR(40),                                   -- null: open from the start
    max_outstanding     BIGINT        NOT NULL CHECK (max_outstanding > 0),
    terms_weeks         INT[]         NOT NULL,                        -- allowed terms, ascending
    min_rate_bp         INT           NOT NULL CHECK (min_rate_bp > 0),
    max_rate_bp         INT           NOT NULL,
    sort_order          SMALLINT      NOT NULL UNIQUE,
    CHECK (max_rate_bp >= min_rate_bp),
    CHECK (cardinality(terms_weeks) >= 1)
);

INSERT INTO bank (bank_id, name, unlock_research_id, max_outstanding, terms_weeks, min_rate_bp, max_rate_bp,
                  sort_order) VALUES
('MINIBANK',  'Minibank',          NULL,         2000000,   '{4,8,12}',         800, 1600, 1),
('HARBOUR',   'Harbour Bank',      'GEN-BANK-1', 8000000,   '{4,8,12,26}',      600, 1300, 2),
('NORTHLINE', 'Northline Credit',  'GEN-BANK-2', 25000000,  '{8,12,26,52}',     500, 1100, 3),
('SUMMIT',    'Summit Capital',    'GEN-BANK-3', 80000000,  '{8,12,26,52}',     450,  950, 4),
('ATLAS',     'Atlas Global Bank', 'GEN-BANK-4', 250000000, '{12,26,52,104}',   400,  800, 5);

-- Replica of the Research context: banks a player has unlocked (BANK_UNLOCK effects of
-- research.ResearchCompleted). MINIBANK needs no row. Insert-only (ON CONFLICT DO NOTHING).
CREATE TABLE unlocked_bank (
    player_id     UUID          NOT NULL,
    bank_id       VARCHAR(20)   NOT NULL REFERENCES bank (bank_id),
    research_id   VARCHAR(40),
    unlocked_at   TIMESTAMPTZ   NOT NULL,                              -- occurredAt of the event
    PRIMARY KEY (player_id, bank_id)
);

-- Loan aggregate. At most one money request is in flight per loan (pending_request_id): the
-- disbursement credit, one installment debit or one repayment debit.
CREATE TABLE loan (
    loan_id               UUID          PRIMARY KEY,
    player_id             UUID          NOT NULL,
    bank_id               VARCHAR(20)   NOT NULL REFERENCES bank (bank_id),
    principal             BIGINT        NOT NULL CHECK (principal > 0),
    annual_rate_bp        INT           NOT NULL CHECK (annual_rate_bp > 0),
    charges               BIGINT        NOT NULL CHECK (charges >= 0),
    total                 BIGINT        NOT NULL,
    term_weeks            INT           NOT NULL CHECK (term_weeks >= 1),
    weekly_payment        BIGINT        NOT NULL CHECK (weekly_payment >= 0),
    remaining             BIGINT        NOT NULL CHECK (remaining >= 0),
    weeks_left            INT           NOT NULL CHECK (weeks_left >= 0),
    status                VARCHAR(25)   NOT NULL CHECK (status IN ('PENDING_DISBURSEMENT', 'ACTIVE', 'CLOSED', 'DEFAULTED')),
    consecutive_misses    INT           NOT NULL DEFAULT 0 CHECK (consecutive_misses >= 0),
    disburse_request_id   UUID          NOT NULL UNIQUE,
    disbursement_resends  INT           NOT NULL DEFAULT 0 CHECK (disbursement_resends >= 0),
    requested_at          TIMESTAMPTZ   NOT NULL,                      -- real time
    disbursed_at          TIMESTAMPTZ,                                 -- real time
    scheduled_due_at      TIMESTAMPTZ,                                 -- game time: the weekly due date
    next_attempt_at       TIMESTAMPTZ,                                 -- game time: when the job charges next
    closed_at             TIMESTAMPTZ,
    defaulted_at          TIMESTAMPTZ,
    pending_request_id    UUID,
    pending_kind          VARCHAR(15)   CHECK (pending_kind IN ('DISBURSEMENT', 'INSTALLMENT', 'REPAYMENT')),
    pending_since         TIMESTAMPTZ,                                 -- real time
    CHECK (total = principal + charges),
    CHECK ((pending_request_id IS NULL) = (pending_kind IS NULL) AND (pending_kind IS NULL) = (pending_since IS NULL)),
    CHECK ((status = 'PENDING_DISBURSEMENT') = (pending_kind IS NOT NULL AND pending_kind = 'DISBURSEMENT')),
    CHECK (status = 'PENDING_DISBURSEMENT' OR disbursed_at IS NOT NULL),
    CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL)),
    CHECK ((status = 'CLOSED') = (remaining = 0))
);
CREATE INDEX ix_loan_player ON loan (player_id, requested_at);
-- Installment job claim: active loans due in game time with no request in flight.
CREATE INDEX ix_loan_due ON loan (next_attempt_at, loan_id) WHERE status = 'ACTIVE' AND pending_request_id IS NULL;
-- Payment timeout job claim.
CREATE INDEX ix_loan_pending ON loan (pending_since, loan_id) WHERE pending_request_id IS NOT NULL;

-- Installment attempts of a loan (child of loan, written only under its row lock). Every attempt is
-- a new row with the next number, so each has its own wallet request id (a retry after a miss is
-- installment k + 1: the wallet de-duplicates by request id and would replay a rejection).
CREATE TABLE installment (
    loan_id            UUID          NOT NULL REFERENCES loan (loan_id),
    installment_no     INT           NOT NULL CHECK (installment_no >= 1),
    request_id         UUID          NOT NULL UNIQUE,
    amount             BIGINT        NOT NULL CHECK (amount > 0),
    penalty            BIGINT        NOT NULL DEFAULT 0 CHECK (penalty >= 0),
    status             VARCHAR(10)   NOT NULL CHECK (status IN ('PENDING', 'PAID', 'MISSED', 'TIMED_OUT')),
    due_at             TIMESTAMPTZ   NOT NULL,                         -- game time
    requested_at       TIMESTAMPTZ   NOT NULL,                         -- real time
    resolved_at        TIMESTAMPTZ,
    refund_request_id  UUID          UNIQUE,
    PRIMARY KEY (loan_id, installment_no),
    CHECK ((status = 'PENDING') = (resolved_at IS NULL)),
    CHECK (status = 'MISSED' OR penalty = 0),
    CHECK (refund_request_id IS NULL OR status = 'TIMED_OUT')
);

-- Repayments asked by the player (child of loan, written only under its row lock).
CREATE TABLE repayment (
    loan_id            UUID          NOT NULL REFERENCES loan (loan_id),
    repayment_no       INT           NOT NULL CHECK (repayment_no >= 1),
    request_id         UUID          NOT NULL UNIQUE,
    amount             BIGINT        NOT NULL CHECK (amount > 0),
    full_repayment     BOOLEAN       NOT NULL,
    status             VARCHAR(10)   NOT NULL CHECK (status IN ('PENDING', 'PAID', 'REJECTED', 'CANCELLED')),
    cancel_reason      VARCHAR(100),
    requested_at       TIMESTAMPTZ   NOT NULL,
    resolved_at        TIMESTAMPTZ,
    refund_request_id  UUID          UNIQUE,
    PRIMARY KEY (loan_id, repayment_no),
    CHECK ((status = 'PENDING') = (resolved_at IS NULL)),
    CHECK ((status IN ('REJECTED', 'CANCELLED')) = (cancel_reason IS NOT NULL)),
    CHECK (refund_request_id IS NULL OR status = 'CANCELLED')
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
