-- The Home screen's hubs, projected from network.hub.events.v1 (ADR 0014).
-- One row per opened hub: network.HubOpened inserts or replaces it; HubPurchaseCancelled and every
-- other hub event are ignored (a cancelled purchase never became a hub). No hub-closing event exists
-- yet, so there are no tombstones (when one appears, add them like home_route_closed).
-- event_at = occurredAt of the applied event; an older event is ignored (ADR 0004 decision 1).
-- No foreign key to home_dashboard: hubs may be projected before the player's dashboard row exists.
CREATE TABLE home_hub (
    hub_id     UUID              PRIMARY KEY,
    player_id  UUID              NOT NULL,
    iata       VARCHAR(3)        NOT NULL CHECK (iata ~ '^[A-Z]{3}$'),
    latitude   DOUBLE PRECISION  NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude  DOUBLE PRECISION  NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    event_at   TIMESTAMPTZ       NOT NULL
);
CREATE INDEX ix_home_hub_player ON home_hub (player_id, event_at);
