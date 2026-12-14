package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.ProjectStandingUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RankRecordedFact;
import com.airlinemanager.homeview.application.port.in.StarsChangedFact;
import com.airlinemanager.homeview.application.port.out.HomeStandingRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.function.Predicate;

/** Inbox first, then the player's {@code home.standing} advisory lock, load or start empty, apply, save. */
public class ProjectStandingService implements ProjectStandingUseCase {

    private final HomeStandingRepository standings;
    private final ProcessedEvents processedEvents;

    public ProjectStandingService(HomeStandingRepository standings, ProcessedEvents processedEvents) {
        this.standings = standings;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public ProjectionOutcome starsChanged(StarsChangedFact f) {
        return project(f.eventId(), f.playerId(),
                s -> s.starsChanged(f.gameDay(), f.stars(), f.tier(), f.sevenDayAverage(), f.occurredAt()));
    }

    @Override
    @Transactional
    public ProjectionOutcome rankRecorded(RankRecordedFact f) {
        return project(f.eventId(), f.playerId(), s -> s.rankRecorded(f.gameDay(), f.position(), f.players(),
                f.sevenDayAverage(), f.stars(), f.tier(), f.occurredAt()));
    }

    private ProjectionOutcome project(UUID eventId, PlayerId playerId, Predicate<HomeStanding> apply) {
        if (!processedEvents.markProcessed(eventId)) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        standings.lockForProjection(playerId);
        HomeStanding current = standings.findById(playerId).orElseGet(() -> HomeStanding.empty(playerId));
        if (!apply.test(current)) {
            return ProjectionOutcome.STALE_EVENT;
        }
        standings.save(current);
        return ProjectionOutcome.APPLIED;
    }
}
