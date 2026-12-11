-- Cached clock settings of the World context (from world.GameWorldStarted), one row (id = 1).
-- Game time is not stored: GET /api/home/me computes game_epoch + (now - started_at) * speed.
-- world_event_at = occurredAt of the applied event; older events are ignored (ADR 0004 / 0005).
CREATE TABLE game_clock (
    id              SMALLINT     PRIMARY KEY CHECK (id = 1),
    game_epoch      TIMESTAMPTZ  NOT NULL,
    started_at      TIMESTAMPTZ  NOT NULL,
    speed           INT          NOT NULL CHECK (speed >= 1),
    world_event_at  TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
);
