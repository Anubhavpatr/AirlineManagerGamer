package com.airlinemanager.progression.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.progression.application.port.in.AllocateCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.out.CharacteristicPointsRepository;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import com.airlinemanager.progression.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * {@code POST /api/progression/characteristic-points}: the points row under {@code PESSIMISTIC_WRITE}, the
 * domain checks, save, {@code CharacteristicPointsAllocated} through the outbox. A player without a row has
 * an empty pool: nothing is inserted, the domain answers {@code progression.points_unavailable}.
 */
public class AllocateCharacteristicPointsService implements AllocateCharacteristicPointsUseCase {

    private final CharacteristicPointsRepository points;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public AllocateCharacteristicPointsService(CharacteristicPointsRepository points,
                                               DomainEventPublisher eventPublisher, Clock clock) {
        this.points = points;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void allocate(PlayerId playerId, String characteristic, int amount) {
        Characteristic target = Characteristic.parse(characteristic);
        CharacteristicPoints pool = points.findByIdForUpdate(playerId)
                .orElseGet(() -> CharacteristicPoints.empty(playerId));
        pool.allocate(target, amount, clock.instant());
        points.save(pool);
        eventPublisher.publish(pool.pullDomainEvents());
    }
}
