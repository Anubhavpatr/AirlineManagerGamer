package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.ReplicateServiceUnlocksUseCase;
import com.airlinemanager.operations.application.port.in.ServiceUnlockFact;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.ServiceUnlocks;
import com.airlinemanager.operations.domain.model.ServiceUnlock;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Replicates the {@code SERVICE_UNLOCK} effects of one {@code ResearchCompleted} into {@code service_unlock}
 * (round 11 brief S-c), in one transaction with its inbox row. Unlocks are never taken back: each row is inserted
 * with {@code ON CONFLICT DO NOTHING} and never updated, so no row lock is taken and redeliveries change nothing.
 *
 * <p>The inbox key is derived from the event id ({@link #inboxKey}): the same event may also carry study discounts,
 * which {@code ApplyStudyDiscountsService} records under the event id itself in its own transaction.
 */
public class ReplicateServiceUnlocksService implements ReplicateServiceUnlocksUseCase {

    private final ServiceUnlocks unlocks;
    private final ProcessedEvents processedEvents;

    public ReplicateServiceUnlocksService(ServiceUnlocks unlocks, ProcessedEvents processedEvents) {
        this.unlocks = unlocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(ServiceUnlockFact fact) {
        if (!processedEvents.markProcessed(inboxKey(fact.eventId()))) {
            return Outcome.DUPLICATE_EVENT;
        }
        boolean inserted = false;
        for (ServiceUnlock unlock : fact.unlocks()) {
            inserted |= unlocks.insertIfAbsent(unlock);
        }
        return inserted ? Outcome.APPLIED : Outcome.NO_CHANGE;
    }

    /** A name-based UUID of {@code service-unlock:<eventId>}, stable across redeliveries. */
    public static UUID inboxKey(UUID eventId) {
        return UUID.nameUUIDFromBytes(("service-unlock:" + eventId).getBytes(StandardCharsets.UTF_8));
    }
}
