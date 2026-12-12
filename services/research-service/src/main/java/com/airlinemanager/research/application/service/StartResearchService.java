package com.airlinemanager.research.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.StartResearchUseCase;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.model.DurationScale;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.StartOutcome;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Starts a research. Lock order: (profile missing only) the advisory lock {@code research.cursor:<playerId>}
 * and the inserts, then the {@code player_research} row {@code PESSIMISTIC_WRITE}. The domain checks the
 * tree, the one-active rule and the prerequisites under that lock; the debit goes to the outbox in the
 * same transaction.
 */
public class StartResearchService implements StartResearchUseCase {

    private final PlayerResearchRepository researches;
    private final ProfileOpener opener;
    private final ResearchCatalogue catalogue;
    private final DomainEventPublisher eventPublisher;
    private final DurationScale scale;
    private final Clock clock;

    public StartResearchService(PlayerResearchRepository researches, ProfileOpener opener, ResearchCatalogue catalogue,
                                DomainEventPublisher eventPublisher, DurationScale scale, Clock clock) {
        this.researches = researches;
        this.opener = opener;
        this.catalogue = catalogue;
        this.eventPublisher = eventPublisher;
        this.scale = scale;
        this.clock = clock;
    }

    @Override
    @Transactional
    public StartOutcome start(PlayerId playerId, ResearchId researchId) {
        ResearchTree tree = catalogue.tree();
        tree.require(researchId); // 404 before any write
        Instant now = clock.instant();
        PlayerResearch research = researches.findForUpdate(playerId).orElseGet(() -> {
            opener.openIfAbsent(playerId, now);
            return researches.findForUpdate(playerId)
                    .orElseThrow(() -> new IllegalStateException("Profile of " + playerId + " not opened"));
        });
        StartOutcome outcome = research.start(tree, researchId, scale, now);
        researches.save(research);
        eventPublisher.publish(research.pullDomainEvents());
        return outcome;
    }
}
