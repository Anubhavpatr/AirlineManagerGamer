-- Round 9 (brief section B3, ADR 0031): the spending level and the round trip of an assignment.
--
-- spending_level_history: the player's expenses scale (-500..+500), one row per change, applying from
-- effective_from_game_day until the next row (level 0 before the first). One change per game day
-- (cooldown measured from changed_at_game). The first row of a player is inserted under the advisory xact lock
-- operations.spending:<playerId>; later changes lock the newest row FOR UPDATE. The PK is the backstop.
CREATE TABLE spending_level_history (
    player_id                UUID         NOT NULL,
    effective_from_game_day  DATE         NOT NULL,
    level                    SMALLINT     NOT NULL CHECK (level BETWEEN -500 AND 500),
    changed_at_game          TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, effective_from_game_day)
);

-- fleet.AircraftAssigned.roundTripMinutes (round 7 additive field), for the RELIABILITY characteristic.
-- Null for segments opened before this migration and for events without it (utilisation 0.8 then).
ALTER TABLE flown_aircraft ADD COLUMN round_trip_minutes INT
    CHECK (round_trip_minutes IS NULL OR round_trip_minutes > 0);
