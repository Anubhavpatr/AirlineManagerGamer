package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Tier;

import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /api/progression/ranking}: one page of the newest snapshot ({@code gameDay null} and no entries
 * before the first). {@code players} counts the entries of the filter; {@code me} is the caller's own line
 * (its position in the whole snapshot), {@code null} when unranked.
 */
public record RankingView(LocalDate gameDay, int players, int page, int pageSize, List<Line> entries, Line me) {

    /** One line; {@code displayName} is the only data shown about another player. */
    public record Line(int position, PlayerId playerId, String displayName, long sevenDayAverage, int stars,
                       Tier tier) {
    }
}
