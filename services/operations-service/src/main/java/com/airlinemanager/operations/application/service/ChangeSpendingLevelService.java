package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.ChangeSpendingLevelUseCase;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.SpendingLevels;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SpendingChange;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Changes the player's spending level from the next game day (round 9 brief, B3). Free; one change per game day.
 * Lock order: the newest {@code spending_level_history} row {@code PESSIMISTIC_WRITE}; when the player has none,
 * the advisory xact lock {@code operations.spending:<playerId>} and a second read, so two first changes never both
 * pass the cooldown check. The new row's PK {@code (player_id, effective_from_game_day)} is the backstop.
 */
public class ChangeSpendingLevelService implements ChangeSpendingLevelUseCase {

    private final SpendingLevels spending;
    private final GameClockRepository clocks;
    private final Duration cooldown;
    private final Clock clock;

    public ChangeSpendingLevelService(SpendingLevels spending, GameClockRepository clocks, Duration cooldown,
                                      Clock clock) {
        this.spending = spending;
        this.clocks = clocks;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    @Override
    @Transactional
    public SpendingChange changeSpendingLevel(PlayerId playerId, int level) {
        SpendingLevel value = new SpendingLevel(level);
        Instant gameNow = clocks.current().gameTimeAt(clock.instant());
        Optional<SpendingChange> newest = spending.findNewestForUpdate(playerId);
        if (newest.isEmpty()) {
            spending.lockFirstChange(playerId);
            newest = spending.findNewestForUpdate(playerId);
        }
        SpendingChange change = SpendingChange.decide(playerId, newest, value, gameNow, cooldown);
        spending.insert(change);
        return change;
    }
}
