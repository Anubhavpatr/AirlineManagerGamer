-- Round 9 (brief sections B1 and B4, ADR 0031).
--
-- loan_charge: replica of banking.loan.events.v1 (LoanDisbursed -> ACTIVE, LoanTermsChanged -> new weekly
-- payment when changed_at is newer, LoanRepaid -> CLOSED, LoanDefaulted -> DEFAULTED, still charged). First row
-- INSERT ... ON CONFLICT DO NOTHING, later changes under the row lock.
CREATE TABLE loan_charge (
    loan_id         UUID          PRIMARY KEY,
    player_id       UUID          NOT NULL,
    weekly_payment  BIGINT        NOT NULL CHECK (weekly_payment >= 0),
    status          VARCHAR(10)   NOT NULL CHECK (status IN ('ACTIVE', 'CLOSED', 'DEFAULTED')),
    changed_at      TIMESTAMPTZ   NOT NULL
);
CREATE INDEX ix_loan_charge_player ON loan_charge (player_id);

-- characteristic_allocation: replica of progression.CharacteristicPointsAllocated (the allocated total per
-- characteristic); the larger total wins (conditional upsert).
CREATE TABLE characteristic_allocation (
    player_id       UUID          NOT NULL,
    characteristic  VARCHAR(30)   NOT NULL CHECK (characteristic IN ('VALUE_FOR_MONEY', 'COMFORT', 'RELIABILITY',
                                                                      'ONBOARD_EXPERIENCE', 'EXTRAS')),
    total           INT           NOT NULL CHECK (total >= 0),
    allocated_at    TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (player_id, characteristic)
);

-- The day's loan charges, read at settlement and stored (structural profit = profit - loan_charges).
-- Results settled before this migration had none.
ALTER TABLE daily_result ADD COLUMN loan_charges BIGINT NOT NULL DEFAULT 0 CHECK (loan_charges >= 0);
