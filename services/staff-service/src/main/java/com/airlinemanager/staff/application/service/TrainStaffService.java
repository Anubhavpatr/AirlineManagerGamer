package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.TrainStaffUseCase;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Requests a training (round 12 brief T-c). Lock order: the workforce row ({@code PESSIMISTIC_WRITE}), then its
 * training rows (the partial unique index on the pending one is the backstop). Without a workforce (no asset yet) the
 * domain refuses with an empty one, which is never saved. The debit leaves through the outbox.
 */
public class TrainStaffService implements TrainStaffUseCase {

    private final WorkforceRepository workforces;
    private final DomainEventPublisher eventPublisher;
    private final Wages wages;
    private final TrainingCosts costs;
    private final Clock clock;

    public TrainStaffService(WorkforceRepository workforces, DomainEventPublisher eventPublisher, Wages wages,
                             TrainingCosts costs, Clock clock) {
        this.workforces = workforces;
        this.eventPublisher = eventPublisher;
        this.wages = wages;
        this.costs = costs;
        this.clock = clock;
    }

    @Override
    @Transactional
    public TrainingRequest train(PlayerId playerId, String area, String step, Integer workers) {
        Optional<Workforce> found = workforces.findByIdForUpdate(playerId);
        Workforce workforce = found.orElseGet(() -> Workforce.start(playerId, wages));
        TrainingRequest training = workforce.requestTraining(area, step, workers, UUID.randomUUID(), costs,
                clock.instant());
        if (found.isEmpty()) {
            throw new IllegalStateException("An empty workforce cannot train"); // the domain refuses first
        }
        workforces.save(workforce);
        eventPublisher.publish(workforce.pullDomainEvents());
        return training;
    }
}
