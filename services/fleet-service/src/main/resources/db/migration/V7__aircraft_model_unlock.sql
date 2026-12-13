-- Round 8 (brief section C.1, ADR 0028): aircraft models gated by a research of the Research context.
-- A gated model has unlock_research_id = 'AIR-<modelId>'; KS-40, KS-70 and AL-100 stay open (NULL).
-- player_unlocked_model is fleet's replica of research.ResearchCompleted AIRCRAFT_UNLOCK effects: one
-- row per player and model, inserted with ON CONFLICT DO NOTHING (the PK is the only coordination).
-- Aircraft already owned are never touched: the gate applies to new orders only.
ALTER TABLE aircraft_model ADD COLUMN unlock_research_id VARCHAR(40);

UPDATE aircraft_model SET unlock_research_id = 'AIR-' || model_id
 WHERE model_id IN ('AL-140', 'MR-170', 'MR-200', 'NS-230', 'NS-260', 'MR-300', 'AL-330', 'NS-400', 'MR-500');

CREATE TABLE player_unlocked_model (
    player_id    UUID          NOT NULL,
    model_id     VARCHAR(10)   NOT NULL REFERENCES aircraft_model (model_id),
    research_id  VARCHAR(40),
    unlocked_at  TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (player_id, model_id)
);
