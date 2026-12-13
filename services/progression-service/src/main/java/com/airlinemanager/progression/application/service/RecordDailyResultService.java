package com.airlinemanager.progression.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.progression.application.port.in.DailyResultFact;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase;
import com.airlinemanager.progression.application.port.out.ProcessedEvents;
import com.airlinemanager.progression.application.port.out.StandingRepository;
import com.airlinemanager.progression.domain.model.ResultDay;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Standing;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * A daily result into the player's standing (round 9 brief, A). Lock order: inbox, then the standing row
 * ({@code PESSIMISTIC_WRITE}); for the first day the advisory xact lock {@code progression.standing:<playerId>}
 * and a second locked read before the insert.
 */
public class RecordDailyResultService implements RecordDailyResultUseCase {

    private final StandingRepository standings;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final StarRules rules;
    private final Clock clock;

    public RecordDailyResultService(StandingRepository standings, ProcessedEvents processedEvents,
                                    DomainEventPublisher eventPublisher, StarRules rules, Clock clock) {
        this.standings = standings;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.rules = rules;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Outcome dailyResult(DailyResultFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        ResultDay day = ResultDay.of(f.structuralProfit(), f.profit(), f.unpaidAmount());
        Standing standing = standings.findByIdForUpdate(f.playerId()).orElseGet(() -> {
            standings.lockFirstInsert(f.playerId());
            return standings.findByIdForUpdate(f.playerId()).orElseGet(() -> Standing.start(f.playerId()));
        });
        Standing.Outcome outcome = standing.recordDay(f.gameDay(), day.structuralProfit(), day.structural(), rules,
                clock.instant());
        if (outcome == Standing.Outcome.RECORDED || outcome == Standing.Outcome.REPLACED) {
            standings.save(standing);
            eventPublisher.publish(standing.pullDomainEvents());
        }
        return Outcome.valueOf(outcome.name());
    }
}
