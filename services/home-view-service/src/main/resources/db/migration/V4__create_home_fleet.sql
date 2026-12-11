-- The Home screen's Fleet button, projected from fleet.aircraft.events.v1 (ADR 0012).
-- One row per player, created by the player's first fleet event (no row = "fleet": null).
-- Counters change by deltas, once per eventId (inbox): AircraftDelivered +1 aircraft and +1 unassigned,
-- AircraftAssigned -1 unassigned, AircraftUnassigned +1 unassigned. A delta that would leave
-- 0 <= unassigned_count <= aircraft_count is clamped (and logged), never stored.
-- event_at = occurredAt of the last applied event; an older event is ignored (ADR 0004 decision 1).
-- No foreign key to home_dashboard: fleet events may be projected before the dashboard row exists.
CREATE TABLE home_fleet (
    player_id         UUID         PRIMARY KEY,
    aircraft_count    INTEGER      NOT NULL CHECK (aircraft_count >= 0),
    unassigned_count  INTEGER      NOT NULL CHECK (unassigned_count >= 0),
    event_at          TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_home_fleet_unassigned_le_aircraft CHECK (unassigned_count <= aircraft_count)
);
