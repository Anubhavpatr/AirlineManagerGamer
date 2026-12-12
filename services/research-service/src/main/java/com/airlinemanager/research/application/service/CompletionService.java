package com.airlinemanager.research.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.CompleteResearchUseCase;
import com.airlinemanager.research.application.port.in.JobRowOutcome;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Completes due researches (job {@code research.completion}). The claim is a short transaction
 * ({@code FOR UPDATE OF player_research SKIP LOCKED}, ≤ 25); each player is then one mini transaction:
 * the {@code player_research} row {@code FOR UPDATE SKIP LOCKED} (held elsewhere: {@code BUSY}), domain
 * re-check {@code completeDue}, {@code ResearchCompleted} to the outbox. Only that row is locked.
 */
public class CompletionService implements CompleteResearchUseCase {

    private final PlayerResearchRepository researches;
    private final ResearchCatalogue catalogue;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public CompletionService(PlayerResearchRepository researches, ResearchCatalogue catalogue,
                             DomainEventPublisher eventPublisher, Clock clock) {
        this.researches = researches;
        this.catalogue = catalogue;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public List<PlayerId> claimDue(PlayerId after, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        return researches.claimCompletionDueSkipLocked(after, clock.instant(), limit);
    }

    @Override
    @Transactional
    public JobRowOutcome completeNext(PlayerId playerId) {
        Optional<PlayerResearch> locked = researches.findForUpdateSkipLocked(playerId);
        if (locked.isEmpty()) {
            return JobRowOutcome.BUSY;
        }
        PlayerResearch research = locked.get();
        if (!research.completeDue(catalogue.tree(), clock.instant())) {
            return JobRowOutcome.NOTHING_DUE;
        }
        researches.save(research);
        eventPublisher.publish(research.pullDomainEvents());
        return JobRowOutcome.APPLIED;
    }
}
