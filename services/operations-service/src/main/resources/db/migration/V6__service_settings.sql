-- Round 11 (brief PART 1 S-b and S-c, ADR 0038): passenger services.
--
-- service_setting_history: one row per change of one service of a player (settings -2..+2), applying from
-- effective_from_game_day until the service's next row (0 before its first row). One change per service and game
-- day (cooldown measured from changed_at_game). The first row of a service is inserted under the advisory xact lock
-- operations.service:<playerId>:<serviceId>; later changes lock the service's newest row FOR UPDATE. The PK is the
-- backstop. The catalogue itself is a Java constant (ServiceCatalogue), so service_id is not a foreign key; the
-- CHECK keeps it to the round 11 ids.
CREATE TABLE service_setting_history (
    player_id                UUID         NOT NULL,
    service_id               VARCHAR(20)  NOT NULL CHECK (service_id IN ('DESKS', 'LOUNGES', 'BAGGAGE', 'GATES',
                                 'SEAT_PITCH', 'CATERING', 'ENTERTAINMENT', 'CREW_RATIO', 'STOPOVERS', 'RAIL_LINKS',
                                 'CLUB', 'SAFETY_AUDITS')),
    effective_from_game_day  DATE         NOT NULL,
    setting                  SMALLINT     NOT NULL CHECK (setting BETWEEN -2 AND 2),
    changed_at_game          TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, service_id, effective_from_game_day)
);

-- service_unlock: replica of research.ResearchCompleted SERVICE_UNLOCK effects (ref <SERVICE_ID>:<SIDE>).
-- Inserted with ON CONFLICT DO NOTHING and never updated or deleted (unlocks are never taken back).
CREATE TABLE service_unlock (
    player_id     UUID         NOT NULL,
    service_id    VARCHAR(20)  NOT NULL,
    side          VARCHAR(10)  NOT NULL CHECK (side IN ('PREMIUM', 'BUDGET')),
    research_id   VARCHAR(40)  NOT NULL,
    completed_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, service_id, side)
);
