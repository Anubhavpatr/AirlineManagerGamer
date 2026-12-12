-- Round 7, ADR 0023: the Home screen's daily result, projected from operations.result.events.v1.
-- One row per player, created by the player's first DailyResultSettled or DailyResultUnpaid
-- (no row = "operations": null). Only the latest game day is kept: an event for an older game day,
-- or an earlier event of the same day, is ignored; each eventId is applied once (inbox).
-- Whole CASH. DailyResultSettled: revenue, costs, profit, unpaid = false. DailyResultUnpaid carries
-- only the amount the wallet could not take: profit = -amount, revenue and costs NULL, unpaid = true.
-- event_at = occurredAt of the applied event. No foreign key to home_dashboard: results may be
-- projected before the dashboard row exists.
CREATE TABLE home_operations (
    player_id  UUID         PRIMARY KEY,
    game_day   DATE         NOT NULL,
    revenue    BIGINT,
    costs      BIGINT,
    profit     BIGINT       NOT NULL,
    unpaid     BOOLEAN      NOT NULL,
    event_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_home_operations_figures CHECK (unpaid OR (revenue IS NOT NULL AND costs IS NOT NULL))
);
