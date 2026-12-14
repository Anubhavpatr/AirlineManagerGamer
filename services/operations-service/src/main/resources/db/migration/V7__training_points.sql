-- Round 12 (brief PART 1 T-f, ADR 0041): the staff training term T[c] of the characteristics.
--
-- training_points_history: replica of staff.TrainingPointsChanged v1 (staff.workforce.events.v1). One row per
-- player and game day from which the points apply (the game day of changedAt by the game_clock replica, + 1),
-- until the player's next row (0 before the first). The settlement of day D reads the newest row with
-- effective_from_game_day <= D. A row is inserted with INSERT ... ON CONFLICT DO NOTHING; a second event for the
-- same day locks the row FOR UPDATE and replaces it only when its changed_at is newer (an older one is ignored).
-- The PK is the backstop.
CREATE TABLE training_points_history (
    player_id                UUID         NOT NULL,
    effective_from_game_day  DATE         NOT NULL,
    value_for_money          INT          NOT NULL CHECK (value_for_money >= 0),
    comfort                  INT          NOT NULL CHECK (comfort >= 0),
    reliability              INT          NOT NULL CHECK (reliability >= 0),
    onboard_experience       INT          NOT NULL CHECK (onboard_experience >= 0),
    extras                   INT          NOT NULL CHECK (extras >= 0),
    safety                   INT          NOT NULL CHECK (safety >= 0),
    changed_at               TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, effective_from_game_day)
);
