package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.CargoUnlocksFact;
import com.airlinemanager.cargo.application.port.in.ReplicateUnlocksUseCase;
import com.airlinemanager.cargo.application.port.out.CargoCursorRepository;
import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.application.port.out.ProcessedEvents;
import com.airlinemanager.cargo.domain.model.CargoCursor;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import org.springframework.transaction.annotation.Transactional;

/**
 * What research has opened. The unlock of cargo also creates the player's settlement cursor at the game day of the
 * event, so only players who may use cargo are ever settled. Lock order: the unlock rows, then the cursor, all by
 * {@code INSERT … ON CONFLICT DO NOTHING}.
 */
public class ReplicateUnlocksService implements ReplicateUnlocksUseCase {

    private final CargoUnlockRepository unlocks;
    private final CargoCursorRepository cursors;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ReplicateUnlocksService(CargoUnlockRepository unlocks, CargoCursorRepository cursors,
                                   GameClockRepository clocks, ProcessedEvents processedEvents) {
        this.unlocks = unlocks;
        this.cursors = cursors;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(CargoUnlocksFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        boolean changed = false;
        for (CargoUnlock unlock : f.unlocks()) {
            changed |= unlocks.insertIfAbsent(unlock);
        }
        if (f.unlocks().stream().anyMatch(CargoUnlock::isCargo)) {
            changed |= cursors.insertIfAbsent(new CargoCursor(f.playerId(),
                    clocks.current().gameDayAt(f.occurredAt())));
        }
        return changed ? Outcome.APPLIED : Outcome.NO_CHANGE;
    }
}
