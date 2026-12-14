-- Round 12 part 2 (ADR 0042, brief M-a and M-b): financial-markets loans, the credit rating and the
-- structural profit replica that judges the forecasts. No version columns (ADR 0001, ADR 0019).

-- A loan is an express loan (rounds 8 to 11, every existing row) or a market loan.
ALTER TABLE loan ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'EXPRESS' CHECK (kind IN ('EXPRESS', 'MARKET'));

-- The forecast of a market loan: inserted with the loan (write-once columns), judged once by the
-- credit rating (actual, score_change, judged_at). actual NULL with a judgement: the day had no result.
CREATE TABLE market_forecast (
    loan_id            UUID          PRIMARY KEY REFERENCES loan (loan_id),
    player_id          UUID          NOT NULL,
    forecast_game_day  DATE          NOT NULL,                        -- game day the forecast is about
    forecast           BIGINT        NOT NULL,                        -- whole CASH, may be negative
    actual             BIGINT,                                        -- whole CASH, may be negative
    score_change       INT,
    judged_at          TIMESTAMPTZ,                                   -- real time; the "judged once" backstop
    CHECK ((judged_at IS NULL) = (score_change IS NULL)),
    CHECK (judged_at IS NOT NULL OR actual IS NULL)
);
-- At most one unjudged forecast per player (brief M-b: one at a time), and the judging claim.
CREATE UNIQUE INDEX ux_market_forecast_pending ON market_forecast (player_id) WHERE judged_at IS NULL;
CREATE INDEX ix_market_forecast_judged ON market_forecast (player_id, judged_at) WHERE judged_at IS NOT NULL;

-- The credit rating of a player: one row, created on first use (insert-if-absent, then row lock).
-- Rating index = floor(score / 10): C, B, BB, BBB, A, AA, AAA.
CREATE TABLE credit_rating (
    player_id   UUID          PRIMARY KEY,
    score       INT           NOT NULL CHECK (score BETWEEN 0 AND 69),
    updated_at  TIMESTAMPTZ   NOT NULL
);

-- Replica of operations' daily results (DailyResultSettled, DailyResultUnpaid v1): the structural
-- profit of a player's settled game day. Insert-if-absent: a day's first result is kept.
CREATE TABLE structural_profit_day (
    player_id          UUID          NOT NULL,
    game_day           DATE          NOT NULL,
    structural_profit  BIGINT        NOT NULL,
    PRIMARY KEY (player_id, game_day)
);
