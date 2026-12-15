package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.RetireStaffUseCase;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.PlayerId;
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
    private final PlayerTerms terms;
    private final Clock clock;

    public RetireStaffService(WorkforceRepository workforces, DomainEventPublisher eventPublisher,
                              PlayerTerms terms, Clock clock) {
        this.workforces = workforces;
        this.eventPublisher = eventPublisher;
        this.terms = terms;
        this.clock = clock;
    }

    @Override
    @Transactional
    public WorkforceView retire(PlayerId playerId, Integer workers) {
        Optional<Workforce> found = workforces.findByIdForUpdate(playerId);
        PlayerTerms.Terms current = terms.of(playerId); // read under the lock
        Workforce workforce = found.orElseGet(() -> Workforce.start(playerId, current.wages()));
        workforce.retire(workers, current.wages(), clock.instant());
        if (found.isEmpty()) {
            throw new IllegalStateException("An empty workforce has no idle staff"); // the domain refuses first
        }
        workforces.save(workforce);
        eventPublisher.publish(workforce.pullDomainEvents());
        return WorkforceView.of(workforce, current.wages(), current.trainingCosts(), current.perks());
    }
}
