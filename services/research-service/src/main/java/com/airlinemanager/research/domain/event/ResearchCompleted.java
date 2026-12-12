package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.Track;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A research is DONE; {@code effects} carry totals where the kind is a total (ADR 0026). */
public record ResearchCompleted(UUID eventId, Instant occurredAt, PlayerId playerId, ResearchId researchId,
                                Track track, int level, Instant completedAt, List<Effect> effects)
        implements DomainEvent {

    public ResearchCompleted {
        effects = List.copyOf(effects);
    }
}
