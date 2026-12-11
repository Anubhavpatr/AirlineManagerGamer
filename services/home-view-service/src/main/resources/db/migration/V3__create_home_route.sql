-- The Home screen's routes (the globe), projected from network.route.events.v1 (ADR 0009).
-- One row per ACTIVE route: network.RouteOpened inserts or replaces it, network.RouteClosed deletes it.
-- event_at = occurredAt of the applied event; an older event is ignored (ADR 0004 decision 1).
-- No foreign key to home_dashboard: routes may be projected before the player's dashboard row exists.
CREATE TABLE home_route (
    route_id   UUID              PRIMARY KEY,
    player_id  UUID              NOT NULL,
    from_iata  VARCHAR(3)        NOT NULL CHECK (from_iata ~ '^[A-Z]{3}$'),
    to_iata    VARCHAR(3)        NOT NULL CHECK (to_iata ~ '^[A-Z]{3}$'),
    from_lat   DOUBLE PRECISION  NOT NULL,
    from_lon   DOUBLE PRECISION  NOT NULL,
    to_lat     DOUBLE PRECISION  NOT NULL,
    to_lon     DOUBLE PRECISION  NOT NULL,
    event_at   TIMESTAMPTZ       NOT NULL
);
CREATE INDEX ix_home_route_player ON home_route (player_id);

-- Tombstones of closed routes. Closing is final for a route id, so a RouteOpened that arrives
-- after its RouteClosed (redelivery, replay, or a close that overtook the open) is ignored instead
-- of bringing the route back. One small row per closed route, kept forever.
CREATE TABLE home_route_closed (
    route_id   UUID         PRIMARY KEY,
    player_id  UUID         NOT NULL,
    event_at   TIMESTAMPTZ  NOT NULL
);
