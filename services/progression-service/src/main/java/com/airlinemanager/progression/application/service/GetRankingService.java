package com.airlinemanager.progression.application.service;

import com.airlinemanager.progression.application.port.in.GetRankingQuery;
import com.airlinemanager.progression.application.port.in.RankingView;
import com.airlinemanager.progression.application.port.out.PlayerNames;
import com.airlinemanager.progression.application.port.out.RankingStore;
import com.airlinemanager.progression.domain.exception.InvalidPageException;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.RankingEntry;
import com.airlinemanager.progression.domain.model.Tier;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** One page of the newest ranking snapshot with display names and the caller's own line. */
public class GetRankingService implements GetRankingQuery {

    /** Shown when the Player context's name has not arrived yet. */
    static final String UNKNOWN_NAME = "Unknown airline";

    private final RankingStore ranking;
    private final PlayerNames names;

    public GetRankingService(RankingStore ranking, PlayerNames names) {
        this.ranking = ranking;
        this.names = names;
    }

    @Override
    @Transactional(readOnly = true)
    public RankingView ranking(PlayerId playerId, String tier, Integer page) {
        Optional<Tier> filter = tier == null || tier.isBlank() ? Optional.empty() : Optional.of(Tier.parse(tier));
        int p = page == null ? 0 : page;
        if (p < 0) {
            throw new InvalidPageException("Pages start at 0, not " + p);
        }
        Optional<LocalDate> day = ranking.latestSnapshotDay();
        if (day.isEmpty()) {
            return new RankingView(null, 0, p, PAGE_SIZE, List.of(), null);
        }
        long offset = (long) p * PAGE_SIZE;
        List<RankingEntry> entries = offset > Integer.MAX_VALUE ? List.of()
                : ranking.page(day.get(), filter, (int) offset, PAGE_SIZE);
        Optional<RankingEntry> me = ranking.entryOf(day.get(), playerId);
        List<PlayerId> ids = new ArrayList<>(entries.stream().map(RankingEntry::playerId).toList());
        me.ifPresent(e -> ids.add(e.playerId()));
        Map<PlayerId, String> shown = names.namesOf(ids);
        return new RankingView(day.get(), ranking.count(day.get(), filter), p, PAGE_SIZE,
                entries.stream().map(e -> line(e, shown)).toList(), me.map(e -> line(e, shown)).orElse(null));
    }

    private static RankingView.Line line(RankingEntry e, Map<PlayerId, String> names) {
        return new RankingView.Line(e.position(), e.playerId(), names.getOrDefault(e.playerId(), UNKNOWN_NAME),
                e.sevenDayAverage(), e.stars(), e.tier());
    }
}
