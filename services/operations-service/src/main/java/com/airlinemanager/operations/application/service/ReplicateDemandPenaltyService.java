package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.DemandPenaltyFact;
import com.airlinemanager.operations.application.port.in.ReplicateDemandPenaltyUseCase;
import com.airlinemanager.operations.application.port.out.DemandPenaltyHistory;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.domain.model.DemandPenaltyChange;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one {@code cargo.CargoServicesChanged} to {@code cargo_demand_penalty_history}, in one transaction with the
 * inbox row (round 13 brief U-d). The penalty applies from the game day after {@code changedAt} (by the cached game
 * clock). Lock order: inbox PK, then the player's row of that day (inserted if absent with {@code ON CONFLICT DO
 * NOTHING}, otherwise loaded {@code PESSIMISTIC_WRITE} and replaced only by a newer {@code changedAt}).
 */
public class ReplicateDemandPenaltyService implements ReplicateDemandPenaltyUseCase {

    private final DemandPenaltyHistory history;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ReplicateDemandPenaltyService(DemandPenaltyHistory history, GameClockRepository clocks,
                                         ProcessedEvents processedEvents) {
        this.history = history;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome cargoServicesChanged(DemandPenaltyFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        DemandPenaltyChange change = new DemandPenaltyChange(f.playerId(),
                DemandPenaltyChange.effectiveFrom(clocks.current().gameTimeAt(f.changedAt())), f.penaltyBp(),
                f.changedAt());
        if (history.insertIfAbsent(change)) {
            return Outcome.INSERTED;
        }
        DemandPenaltyChange current = history.findForUpdate(change.playerId(), change.effectiveFrom())
                .orElseThrow(() -> new IllegalStateException("No cargo_demand_penalty_history row for " + f.playerId()
                        + " on " + change.effectiveFrom()));
        if (!current.isReplacedBy(change)) {
            return Outcome.STALE_EVENT;
        }
        history.save(change);
        return Outcome.UPDATED;
    }
}
