-- Round 13 (brief U-e, ADR 0045): the staff perks a player's research gives. Schema "staff".
--
-- research_perk: the player's totals from research.ResearchCompleted v1 (research.research.events.v1):
-- HIRING_DISCOUNT_PERCENT, TRAINING_DISCOUNT_PERCENT and MANAGER_COVER_BONUS. No row means no perk. Inserted with
-- INSERT ... ON CONFLICT DO NOTHING; a later event locks the row FOR UPDATE and each total only grows. updated_at is
-- the newest completedAt applied. Existing workforces need no change: without a row every value is as before.
CREATE TABLE research_perk (
    player_id                  UUID         PRIMARY KEY,
    hiring_discount_percent    INT          NOT NULL CHECK (hiring_discount_percent BETWEEN 0 AND 99),
    training_discount_percent  INT          NOT NULL CHECK (training_discount_percent BETWEEN 0 AND 99),
    manager_cover_bonus        INT          NOT NULL CHECK (manager_cover_bonus BETWEEN 0 AND 1000),
    updated_at                 TIMESTAMPTZ  NOT NULL
);
