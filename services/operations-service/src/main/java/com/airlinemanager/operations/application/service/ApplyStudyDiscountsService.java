package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.ApplyStudyDiscountsUseCase;
import com.airlinemanager.operations.application.port.in.StudyDiscountFact;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.StudyDiscountRepository;
import com.airlinemanager.operations.domain.model.StudyDiscounts;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies the discount totals of one {@code ResearchCompleted} to {@code player_study_discount}, in one
 * transaction with the inbox row. Lock order: inbox PK, then the player's discount row (inserted if absent with
 * {@code ON CONFLICT DO NOTHING}, then {@code PESSIMISTIC_WRITE}). The domain keeps the larger total and ignores an
 * older {@code completedAt}, so redeliveries and reordering never lower a discount.
 */
public class ApplyStudyDiscountsService implements ApplyStudyDiscountsUseCase {

    private final StudyDiscountRepository discounts;
    private final ProcessedEvents processedEvents;

    public ApplyStudyDiscountsService(StudyDiscountRepository discounts, ProcessedEvents processedEvents) {
        this.discounts = discounts;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(StudyDiscountFact fact) {
        if (!processedEvents.markProcessed(fact.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        StudyDiscounts current = discounts.lockOrCreate(fact.playerId());
        StudyDiscounts next = current;
        if (fact.auditPercent() != null) {
            next = next.withAudit(fact.auditPercent(), fact.completedAt());
        }
        if (fact.simulationPercent() != null) {
            next = next.withSimulation(fact.simulationPercent(), fact.completedAt());
        }
        if (next.equals(current)) {
            return Outcome.NO_CHANGE;
        }
        discounts.save(next);
        return Outcome.APPLIED;
    }
}
