-- Round 10 (brief section B1, ADR 0036).
--
-- payroll_rate: replica of staff.workforce.events.v1 (staff.WorkforceChanged v1): the player's daily payroll.
-- The newer changed_at wins. First row INSERT ... ON CONFLICT DO NOTHING, later changes under the row lock.
CREATE TABLE payroll_rate (
    player_id       UUID          PRIMARY KEY,
    daily_payroll   BIGINT        NOT NULL CHECK (daily_payroll >= 0),
    changed_at      TIMESTAMPTZ   NOT NULL
);

-- The day's payroll, read at settlement and stored (structural profit = profit - loan_charges - payroll).
-- Results settled before this migration had none.
ALTER TABLE daily_result ADD COLUMN payroll BIGINT NOT NULL DEFAULT 0 CHECK (payroll >= 0);
