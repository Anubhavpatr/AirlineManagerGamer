package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.ApplyResearchPerksUseCase;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Recomputes the player's workforce with the stored research perks (round 13 brief U-e): a larger manager cover can
 * lower the payroll. Lock: the workforce row ({@code PESSIMISTIC_WRITE}), then a plain read of {@code research_perk}.
 * {@code WorkforceChanged} is published only when the payroll changed, so a repeat publishes nothing. Without a
 * workforce there is nothing to do: the first asset creates it with the perks of that moment.
 */
public class ApplyResearchPerksService implements ApplyResearchPerksUseCase {

    private final WorkforceRepository workforces;
    private final DomainEventPublisher eventPublisher;
    private final PlayerTerms terms;
    private final Clock clock;

    public ApplyResearchPerksService(WorkforceRepository workforces, DomainEventPublisher eventPublisher,
                                     PlayerTerms terms, Clock clock) {
        this.workforces = workforces;
        this.eventPublisher = eventPublisher;
        this.terms = terms;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Outcome recompute(PlayerId playerId) {
        Optional<Workforce> found = workforces.findByIdForUpdate(playerId);
        if (found.isEmpty()) {
            return Outcome.NO_WORKFORCE;
        }
        Workforce workforce = found.get();
        workforce.termsChanged(terms.of(playerId).wages(), clock.instant());
        List<DomainEvent> events = workforce.pullDomainEvents();
        workforces.save(workforce);
        eventPublisher.publish(events);
        return events.isEmpty() ? Outcome.NO_CHANGE : Outcome.PAYROLL_CHANGED;
    }
}
