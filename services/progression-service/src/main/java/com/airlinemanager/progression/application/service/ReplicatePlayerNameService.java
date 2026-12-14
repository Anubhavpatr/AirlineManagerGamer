package com.airlinemanager.progression.application.service;

import com.airlinemanager.progression.application.port.in.PlayerNameFact;
import com.airlinemanager.progression.application.port.in.ReplicatePlayerNameUseCase;
import com.airlinemanager.progression.application.port.out.PlayerNames;
import com.airlinemanager.progression.application.port.out.ProcessedEvents;
import org.springframework.transaction.annotation.Transactional;

/** Display names: inbox, then one conditional upsert (newest {@code occurredAt} wins; no other lock). */
public class ReplicatePlayerNameService implements ReplicatePlayerNameUseCase {

    private final PlayerNames names;
    private final ProcessedEvents processedEvents;

    public ReplicatePlayerNameService(PlayerNames names, ProcessedEvents processedEvents) {
        this.names = names;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome playerName(PlayerNameFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        return names.upsert(f.playerId(), f.displayName(), f.occurredAt()) ? Outcome.APPLIED : Outcome.STALE_EVENT;
    }
}
