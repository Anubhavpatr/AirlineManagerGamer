package com.airlinemanager.progression.application.service;

import com.airlinemanager.progression.application.port.in.GrantCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.ResearchGrantFact;
import com.airlinemanager.progression.application.port.out.CharacteristicPointsRepository;
import com.airlinemanager.progression.application.port.out.ProcessedEvents;
import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Research points into the pool, once per research (round 9 brief, A). Lock order: inbox, the grant key
 * ({@code INSERT … ON CONFLICT DO NOTHING} on {@code (player_id, research_id)}), then the points row
 * ({@code PESSIMISTIC_WRITE}); for the first grant the advisory xact lock {@code progression.points:<playerId>}
 * and a second locked read before the insert. No event: the pool is private.
 */
public class GrantCharacteristicPointsService implements GrantCharacteristicPointsUseCase {

    private final CharacteristicPointsRepository points;
    private final ProcessedEvents processedEvents;
    private final Clock clock;

    public GrantCharacteristicPointsService(CharacteristicPointsRepository points, ProcessedEvents processedEvents,
                                            Clock clock) {
        this.points = points;
        this.processedEvents = processedEvents;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(ResearchGrantFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        if (f.points() <= 0 || f.researchId() == null || f.researchId().isBlank()) {
            return Outcome.NO_POINTS;
        }
        if (!points.recordGrant(f.playerId(), f.researchId(), f.points(), clock.instant())) {
            return Outcome.DUPLICATE_RESEARCH;
        }
        CharacteristicPoints pool = points.findByIdForUpdate(f.playerId()).orElseGet(() -> {
            points.lockFirstInsert(f.playerId());
            return points.findByIdForUpdate(f.playerId()).orElseGet(() -> CharacteristicPoints.empty(f.playerId()));
        });
        pool.grant(f.points());
        points.save(pool);
        return Outcome.GRANTED;
    }
}
