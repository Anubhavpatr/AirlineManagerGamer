package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import com.airlinemanager.operations.domain.model.SettlementStep;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SettlementCursorTest {

    @Test
    void theOpeningDayIsTheFirstSettled() {
        SettlementCursor cursor = SettlementCursor.start(PLAYER, MONDAY);
        assertThat(cursor.lastSettledGameDay()).isEqualTo(MONDAY.minusDays(1));
        assertThat(cursor.nextStep(MONDAY.minusDays(1), 7)).isInstanceOf(SettlementStep.NothingDue.class);
        assertThat(cursor.nextStep(MONDAY, 7)).isEqualTo(new SettlementStep.Settle(MONDAY));
        assertThat(cursor.nextStep(MONDAY.plusDays(3), 7)).isEqualTo(new SettlementStep.Settle(MONDAY));
    }

    @Test
    void daysBeyondTheCatchUpLimitAreSkippedOnce() {
        SettlementCursor cursor = SettlementCursor.start(PLAYER, MONDAY);
        LocalDate lastComplete = MONDAY.plusDays(20);

        SettlementStep step = cursor.nextStep(lastComplete, 7);

        assertThat(step).isEqualTo(new SettlementStep.Skip(MONDAY, MONDAY.plusDays(13)));
        SettlementCursor skipped = cursor.skippedThrough(MONDAY.plusDays(13));
        assertThat(skipped.nextStep(lastComplete, 7)).isEqualTo(new SettlementStep.Settle(MONDAY.plusDays(14)));
    }

    @Test
    void daysAreSettledInOrderAndTakeTheCarriedLoss() {
        SettlementCursor cursor = SettlementCursor.start(PLAYER, MONDAY).withUnpaidLoss(300).withUnpaidLoss(50);
        assertThat(cursor.carriedLoss()).isEqualTo(350);

        SettlementCursor settled = cursor.settled(MONDAY);
        assertThat(settled.lastSettledGameDay()).isEqualTo(MONDAY);
        assertThat(settled.carriedLoss()).isZero();
        assertThatThrownBy(() -> settled.settled(MONDAY.plusDays(2))).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> settled.skippedThrough(MONDAY)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void skippingKeepsTheCarriedLoss() {
        SettlementCursor cursor = SettlementCursor.start(PLAYER, MONDAY).withUnpaidLoss(300);
        assertThat(cursor.skippedThrough(MONDAY.plusDays(5)).carriedLoss()).isEqualTo(300);
    }
}
