package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.HireStaffUseCase;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Requests a hiring. Lock: the workforce row ({@code PESSIMISTIC_WRITE}). Without a workforce (no asset yet) the
 * domain refuses with an empty one, which is never saved. The debit leaves through the outbox.
 */
public class HireStaffService implements HireStaffUseCase {

    private final WorkforceRepository workforces;
    private final DomainEventPublisher eventPublisher;
    private final PlayerTerms terms;
    private final Clock clock;

    public HireStaffService(WorkforceRepository workforces, DomainEventPublisher eventPublisher, PlayerTerms terms,
                            Clock clock) {
        this.workforces = workforces;
        this.eventPublisher = eventPublisher;
        this.terms = terms;
        this.clock = clock;
    }

    @Override
    @Transactional
    public HiringRequest hire(PlayerId playerId, Integer workers) {
        Optional<Workforce> found = workforces.findByIdForUpdate(playerId);
        Wages wages = terms.of(playerId).wages(); // read under the lock
        Workforce workforce = found.orElseGet(() -> Workforce.start(playerId, wages));
        HiringRequest hiring = workforce.requestHiring(workers, UUID.randomUUID(), wages, clock.instant());
        if (found.isEmpty()) {
            throw new IllegalStateException("An empty workforce cannot hire"); // the domain refuses first
        }
        workforces.save(workforce);
        eventPublisher.publish(workforce.pullDomainEvents());
        return hiring;
    }
}
