package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.ReplicateTrainingPointsUseCase;
import com.airlinemanager.operations.application.port.in.TrainingPointsFact;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.TrainingPointsHistory;
import com.airlinemanager.operations.domain.model.TrainingPointsChange;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one {@code staff.TrainingPointsChanged} to {@code training_points_history}, in one transaction with the
 * inbox row (round 12 brief T-f). The points apply from the game day after {@code changedAt} (by the cached game
 * clock). Lock order: inbox PK, then the player's row of that day (inserted if absent with {@code ON CONFLICT DO
 * NOTHING}, otherwise loaded {@code PESSIMISTIC_WRITE} and replaced only by a newer {@code changedAt}).
 */
public class ReplicateTrainingPointsService implements ReplicateTrainingPointsUseCase {

    private final TrainingPointsHistory history;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ReplicateTrainingPointsService(TrainingPointsHistory history, GameClockRepository clocks,
                                          ProcessedEvents processedEvents) {
        this.history = history;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome trainingPointsChanged(TrainingPointsFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        TrainingPointsChange change = new TrainingPointsChange(f.playerId(),
                TrainingPointsChange.effectiveFrom(clocks.current().gameTimeAt(f.changedAt())), f.points(),
                f.changedAt());
        if (history.insertIfAbsent(change)) {
            return Outcome.INSERTED;
        }
        TrainingPointsChange current = history.findForUpdate(change.playerId(), change.effectiveFrom())
                .orElseThrow(() -> new IllegalStateException("No training_points_history row for " + f.playerId()
                        + " on " + change.effectiveFrom()));
        if (!current.isReplacedBy(change)) {
            return Outcome.STALE_EVENT;
        }
        history.save(change);
        return Outcome.UPDATED;
    }
}
