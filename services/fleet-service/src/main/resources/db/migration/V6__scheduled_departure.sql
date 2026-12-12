-- Weekly calendar of an assigned aircraft (docs/adr/0021-weekly-calendar.md).
-- Each row is one departure: a minute of the week (Monday 00:00 = 0, 10,080 minutes) that starts a
-- block of the aircraft's round_trip_minutes. Blocks never overlap modulo the week (the domain checks
-- it). Child of aircraft: written only with the aircraft, under its PESSIMISTIC_WRITE row lock.
-- aircraft.weekly_rotations stays and is the number of departures (derived, written by the app).

CREATE TABLE scheduled_departure (
    aircraft_id     UUID  NOT NULL REFERENCES aircraft (aircraft_id),
    minute_of_week  INT   NOT NULL CHECK (minute_of_week BETWEEN 0 AND 10079),
    PRIMARY KEY (aircraft_id, minute_of_week)
);

-- Back-fill: every assigned aircraft gets its 6a weekly_rotations as departures back to back from
-- Monday 00:00, at i x round trip. The round trip is the domain's RoundTrip.of(distanceKm, cruiseKmh):
-- 2 x (ceil(distance_km x 60 / cruise_kmh) + 60), ceil as integer (a + b - 1) / b (all values are
-- non-negative, so it equals Math.ceilDiv). Without a replica row it falls back to the stored
-- round_trip_minutes, which is the same formula computed at assignment time. 6a enforced
-- weekly_rotations x round trip <= 10,080, so every block fits in the week.
INSERT INTO scheduled_departure (aircraft_id, minute_of_week)
SELECT a.aircraft_id, (g.i * rt.minutes)::INT
FROM aircraft a
LEFT JOIN route_replica r ON r.route_id = a.route_id
CROSS JOIN LATERAL (
    SELECT COALESCE(2 * ((r.distance_km * 60 + a.cruise_kmh - 1) / a.cruise_kmh + 60),
                    a.round_trip_minutes) AS minutes
) rt
CROSS JOIN LATERAL generate_series(0, a.weekly_rotations - 1) AS g(i)
WHERE a.route_id IS NOT NULL;
