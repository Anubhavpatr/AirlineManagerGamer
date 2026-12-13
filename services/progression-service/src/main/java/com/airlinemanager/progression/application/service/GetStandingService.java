package com.airlinemanager.progression.application.service;

import com.airlinemanager.progression.application.port.in.GetStandingQuery;
import com.airlinemanager.progression.application.port.in.StandingView;
import com.airlinemanager.progression.application.port.out.StandingRepository;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Standing;
import com.airlinemanager.progression.domain.model.Tier;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

public class GetStandingService implements GetStandingQuery {

    private final StandingRepository standings;
    private final StarRules rules;

    public GetStandingService(StandingRepository standings, StarRules rules) {
        this.standings = standings;
        this.rules = rules;
    }

    @Override
    @Transactional(readOnly = true)
    public StandingView standing(PlayerId playerId) {
        Standing standing = standings.find(playerId).orElseGet(() -> Standing.start(playerId));
        int stars = standing.starsOrZero();
        LocalDate end = standing.newestDay().orElse(null);
        List<SevenDays.DayEntry> days = end == null ? List.of() : SevenDays.window(standing.days(), end);
        return new StandingView(stars, Tier.of(stars), standing.sevenDayAverage(), end, days,
                rules.next(stars).orElse(null));
    }
}
