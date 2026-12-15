package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.RetireStaffUseCase;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

/**
 * Retires idle staff (round 12: by level order, T-a; retiring trained staff publishes the changed training points).
 * Lock: the workforce row ({@code PESSIMISTIC_WRITE}); an absent workforce has none idle.
 */
public class RetireStaffService implements RetireStaffUseCase {

    private final WorkforceRepository workforces;
    private final DomainEventPublisher eventPublisher;
    private final Wages wages;
    private final TrainingCosts costs;
    private final Clock clock;

    public RetireStaffService(WorkforceRepository workforces, DomainEventPublisher eventPublisher, Wages wages,
                              Clock clock) {
        this(workforces, eventPublisher, wages, TrainingCosts.defaults(), clock);
    }

    public RetireStaffService(WorkforceRepository workforces, DomainEventPublisher eventPublisher, Wages wages,
                              TrainingCosts costs, Clock clock) {
        this.workforces = workforces;
        this.eventPublisher = eventPublisher;
        this.wages = wages;
        this.costs = costs;
        this.clock = clock;
    }

    @Override
    @Transactional
    public WorkforceView retire(PlayerId playerId, Integer workers) {
        Optional<Workforce> found = workforces.findByIdForUpdate(playerId);
        Workforce workforce = found.orElseGet(() -> Workforce.start(playerId, wages));
        workforce.retire(workers, wages, clock.instant());
        if (found.isEmpty()) {
            throw new IllegalStateException("An empty workforce has no idle staff"); // the domain refuses first
        }
        workforces.save(workforce);
        eventPublisher.publish(workforce.pullDomainEvents());
        return WorkforceView.of(workforce, wages, costs);
    }
}
