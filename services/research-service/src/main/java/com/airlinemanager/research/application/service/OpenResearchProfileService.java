package com.airlinemanager.research.application.service;

import com.airlinemanager.research.application.port.in.OpenResearchProfileUseCase;
import com.airlinemanager.research.application.port.in.PlayerCreatedFact;
import com.airlinemanager.research.application.port.out.ProcessedEvents;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * {@code PlayerCreated}: inbox, then the advisory lock {@code research.cursor:<playerId>}, then the
 * profile and cursor rows if absent. The first budget day is the one the job first sees (the creation day
 * when the game clock runs).
 */
public class OpenResearchProfileService implements OpenResearchProfileUseCase {

    private final ProfileOpener opener;
    private final ProcessedEvents processedEvents;
    private final Clock clock;

    public OpenResearchProfileService(ProfileOpener opener, ProcessedEvents processedEvents, Clock clock) {
        this.opener = opener;
        this.processedEvents = processedEvents;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Outcome playerCreated(PlayerCreatedFact fact) {
        if (!processedEvents.markProcessed(fact.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        return opener.openIfAbsent(fact.playerId(), clock.instant()) ? Outcome.OPENED : Outcome.ALREADY_OPEN;
    }
}
