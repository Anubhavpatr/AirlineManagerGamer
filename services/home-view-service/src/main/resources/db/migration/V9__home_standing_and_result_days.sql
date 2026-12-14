-- Round 9, ADR 0031 (brief B6). Additive Home read model:
-- home_result_day: the last seven game days of results per player (the "lastSevenDays" strip), from
--   DailyResultSettled and DailyResultUnpaid. structural_profit is NULL for events before round 9; an unpaid
--   day without profit stores -amount. Only days within the seven days ending at the newest stored day are
--   kept; for one day the event that occurred last wins. Written under the home.operations:<playerId> lock.
-- home_standing: stars and rank from progression.standing.events.v1 (StarsChanged, RankRecorded); no row =
--   "standing": null. position / players NULL until the first RankRecorded.
-- home_rank_position: the positions of the last seven ranking snapshots of a player.
-- Both standing tables are written under the advisory xact lock home.standing:<playerId>.
CREATE TABLE home_result_day (
    player_id          UUID         NOT NULL,
    game_day           DATE         NOT NULL,
    profit             BIGINT       NOT NULL,
    structural_profit  BIGINT,
    event_at           TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, game_day)
);

CREATE TABLE home_standing (
    player_id          UUID         PRIMARY KEY,
    stars              SMALLINT     NOT NULL CHECK (stars BETWEEN 0 AND 10),
    tier               VARCHAR(12)  NOT NULL,
    seven_day_average  BIGINT       NOT NULL,
    game_day           DATE         NOT NULL,
    stars_event_at     TIMESTAMPTZ,
    position           INT          CHECK (position >= 1),
    players            INT          CHECK (players >= 1),
    rank_game_day      DATE,
    rank_event_at      TIMESTAMPTZ,
    CHECK ((position IS NULL) = (rank_game_day IS NULL))
);

CREATE TABLE home_rank_position (
    player_id  UUID         NOT NULL,
    game_day   DATE         NOT NULL,
    position   INT          NOT NULL CHECK (position >= 1),
    event_at   TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (player_id, game_day)
);
