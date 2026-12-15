-- Round 13 (brief U-d, ADR 0045): the passenger demand penalty of the player's cargo services.
--
-- cargo_demand_penalty_history: replica of cargo.CargoServicesChanged v1 (cargo.services.events.v1). One row per
-- player and game day from which the penalty applies (the game day of changedAt by the game_clock replica, + 1),
-- until the player's next row (0 before the first). The settlement of day D reads the newest row with
-- effective_from_game_day <= D. A row is inserted with INSERT ... ON CONFLICT DO NOTHING; a second event for the
-- same day locks the row FOR UPDATE and replaces it only when its changed_at is newer (an older one is ignored).
-- The PK is the backstop.
CREATE TABLE cargo_demand_penalty_history (
    player_id                UUID         NOT NULL,
    effective_from_game_day  DATE         NOT NULL,
    penalty_bp               INT          NOT NULL CHECK (penalty_bp BETWEEN 0 AND 400),
    changed_at               TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, effective_from_game_day)
);
