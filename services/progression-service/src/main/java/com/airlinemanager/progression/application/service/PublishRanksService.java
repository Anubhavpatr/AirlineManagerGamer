package com.airlinemanager.progression.application.service;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.progression.application.port.in.PublishRanksUseCase;
import com.airlinemanager.progression.application.port.out.RankingStore;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * {@code RankRecorded} for a batch of unpublished entries ({@code FOR UPDATE SKIP LOCKED}, at most
 * {@value #MAX_BATCH}): outbox rows and {@code published = true} in the same mini transaction, so each entry is
 * published once.
 */
public class PublishRanksService implements PublishRanksUseCase {

    private final RankingStore ranking;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public PublishRanksService(RankingStore ranking, DomainEventPublisher eventPublisher, Clock clock) {
        this.ranking = ranking;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public int publishBatch(int limit) {
        List<RankingStore.Publishable> claimed = ranking.claimUnpublished(Math.min(Math.max(limit, 1), MAX_BATCH));
        if (claimed.isEmpty()) {
            return 0;
        }
        Instant now = clock.instant();
        List<DomainEvent> events = claimed.stream()
                .<DomainEvent>map(p -> p.entry().recorded(p.players(), now)).toList();
        ranking.markPublished(claimed.stream().map(RankingStore.Publishable::entry).toList());
        eventPublisher.publish(events);
        return claimed.size();
    }
}
