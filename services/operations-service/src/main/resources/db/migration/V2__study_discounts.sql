-- Round 8 (brief section C.2, ADR 0028): cheaper studies from research.
-- player_study_discount is operations' replica of research.ResearchCompleted AUDIT_DISCOUNT_PERCENT and
-- SIMULATION_DISCOUNT_PERCENT effects. Values are the player's totals: the larger one is kept, and an effect
-- completed before the stored one is ignored (per kind, hence a completed_at per kind). The first row of a
-- player is inserted with ON CONFLICT DO NOTHING, then updated under the row lock.
CREATE TABLE player_study_discount (
    player_id                 UUID         PRIMARY KEY,
    audit_percent             SMALLINT     NOT NULL DEFAULT 0 CHECK (audit_percent BETWEEN 0 AND 100),
    simulation_percent        SMALLINT     NOT NULL DEFAULT 0 CHECK (simulation_percent BETWEEN 0 AND 100),
    audit_completed_at        TIMESTAMPTZ,
    simulation_completed_at   TIMESTAMPTZ,
    updated_at                TIMESTAMPTZ  NOT NULL
);

-- A study keeps the fee before the discount and the discount it got; cost stays the amount debited (and
-- refunded). Studies requested before this migration had no discount: base_cost = cost, discount 0.
ALTER TABLE market_study ADD COLUMN base_cost BIGINT;
UPDATE market_study SET base_cost = cost;
ALTER TABLE market_study ALTER COLUMN base_cost SET NOT NULL;
ALTER TABLE market_study ADD CONSTRAINT ck_market_study_base_cost CHECK (base_cost >= cost);
ALTER TABLE market_study ADD COLUMN discount_percent SMALLINT NOT NULL DEFAULT 0
    CHECK (discount_percent BETWEEN 0 AND 100);
