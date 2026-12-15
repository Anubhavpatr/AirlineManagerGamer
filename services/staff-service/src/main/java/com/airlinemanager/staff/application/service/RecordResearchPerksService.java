package com.airlinemanager.staff.application.service;

import com.airlinemanager.staff.application.port.in.RecordResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.ResearchPerksFact;
import com.airlinemanager.staff.application.port.out.ProcessedEvents;
import com.airlinemanager.staff.application.port.out.ResearchPerkRepository;
import com.airlinemanager.staff.domain.model.ResearchPerkRecord;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the research perks of one event in one transaction with the inbox row (round 13 brief U-e). Lock order: inbox
 * PK, then the player's {@code research_perk} row (inserted if absent with {@code ON CONFLICT DO NOTHING}, otherwise
 * loaded {@code PESSIMISTIC_WRITE}). Each total only grows, so reordering and redelivery never lower a perk. The
 * workforce is not touched here.
 */
public class RecordResearchPerksService implements RecordResearchPerksUseCase {

    private final ResearchPerkRepository perks;
    private final ProcessedEvents processedEvents;

    public RecordResearchPerksService(ResearchPerkRepository perks, ProcessedEvents processedEvents) {
        this.perks = perks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(ResearchPerksFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        ResearchPerkRecord row = new ResearchPerkRecord(f.playerId(), f.perks(), f.completedAt());
        if (perks.insertIfAbsent(row)) {
            return Outcome.APPLIED;
        }
        ResearchPerkRecord current = perks.findForUpdate(f.playerId())
                .orElseThrow(() -> new IllegalStateException("No research_perk row for " + f.playerId()));
        ResearchPerkRecord merged = current.merge(row);
        if (merged.equals(current)) {
            return Outcome.NO_CHANGE;
        }
        perks.save(merged);
        return Outcome.APPLIED;
    }
}
