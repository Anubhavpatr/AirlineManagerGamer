package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.ReplicateTrainingPointsUseCase;
import com.airlinemanager.operations.application.port.in.TrainingPointsFact;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 12 brief T-f with in-memory fakes: the training points replica applies from the next game day, the newer
 * {@code changedAt} of a day wins, a redelivery is a duplicate, and {@code T[c]} reaches the characteristics.
 */
class TrainingPointsUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();

    private static Map<Characteristic, Integer> points(int reliability, int safety) {
        Map<Characteristic, Integer> p = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            p.put(c, 0);
        }
        p.put(Characteristic.RELIABILITY, reliability);
        p.put(Characteristic.SAFETY, safety);
        return p;
    }

    private ReplicateTrainingPointsUseCase.Outcome changed(UUID eventId, PlayerId player,
                                                           Map<Characteristic, Integer> points, Instant at) {
        return h.replicateTraining.trainingPointsChanged(new TrainingPointsFact(eventId, player, points, at));
    }

    @Test
    void thePointsApplyFromTheNextGameDay() {
        // real now = game Monday 10:00 (speed 1)
        assertThat(changed(UUID.randomUUID(), PLAYER, points(10, 20), h.clock.instant()))
                .isEqualTo(ReplicateTrainingPointsUseCase.Outcome.INSERTED);

        assertThat(h.dayCharacteristics.of(PLAYER, MONDAY).training().get(Characteristic.RELIABILITY)).isZero();
        assertThat(h.dayCharacteristics.of(PLAYER, MONDAY).values().of(Characteristic.SAFETY)).isEqualTo(500);
        var tuesday = h.dayCharacteristics.of(PLAYER, MONDAY.plusDays(1));
        assertThat(tuesday.training()).containsEntry(Characteristic.RELIABILITY, 10)
                .containsEntry(Characteristic.SAFETY, 20);
        assertThat(tuesday.values().of(Characteristic.SAFETY)).isEqualTo(520);
        assertThat(tuesday.values().of(Characteristic.RELIABILITY)).isEqualTo(510); // no flight: 500 + T
        assertThat(h.dayCharacteristics.of(OTHER_PLAYER, MONDAY.plusDays(1)).values().of(Characteristic.SAFETY))
                .isEqualTo(500);
    }

    @Test
    void theNewerChangeOfADayWinsAnOlderOneIsIgnoredAndARedeliveryIsADuplicate() {
        Instant t = h.clock.instant();
        UUID first = UUID.randomUUID();
        assertThat(changed(first, PLAYER, points(10, 0), t)).isEqualTo(ReplicateTrainingPointsUseCase.Outcome.INSERTED);
        assertThat(changed(first, PLAYER, points(10, 0), t))
                .isEqualTo(ReplicateTrainingPointsUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(changed(UUID.randomUUID(), PLAYER, points(30, 0), t.plusSeconds(60)))
                .isEqualTo(ReplicateTrainingPointsUseCase.Outcome.UPDATED);
        assertThat(changed(UUID.randomUUID(), PLAYER, points(99, 0), t.plusSeconds(30)))
                .isEqualTo(ReplicateTrainingPointsUseCase.Outcome.STALE_EVENT);
        assertThat(h.trainingPoints.rows).hasSize(1);
        assertThat(h.trainingPoints.locks).hasSize(2); // a second event of the day locks the row
        assertThat(h.dayCharacteristics.trainingOn(PLAYER, MONDAY.plusDays(1)))
                .containsEntry(Characteristic.RELIABILITY, 30);
    }

    @Test
    void aLaterDayGetsItsOwnRowAndEarlierDaysKeepTheirs() {
        changed(UUID.randomUUID(), PLAYER, points(10, 0), h.clock.instant());
        h.advance(Duration.ofDays(1));
        changed(UUID.randomUUID(), PLAYER, points(0, 0), h.clock.instant()); // retired: back to 0 from Wednesday
        assertThat(h.trainingPoints.rows).hasSize(2);
        assertThat(h.dayCharacteristics.trainingOn(PLAYER, MONDAY.plusDays(1)))
                .containsEntry(Characteristic.RELIABILITY, 10);
        assertThat(h.dayCharacteristics.trainingOn(PLAYER, MONDAY.plusDays(2)))
                .containsEntry(Characteristic.RELIABILITY, 0);
        assertThat(h.dayCharacteristics.trainingOn(PLAYER, MONDAY.plusDays(30)))
                .containsEntry(Characteristic.RELIABILITY, 0);
    }

    @Test
    void theCharacteristicsQueryShowsTodaysTrainingPoints() {
        changed(UUID.randomUUID(), PLAYER, points(10, 20), h.clock.instant());
        assertThat(h.getCharacteristics.characteristics(PLAYER).trainingPoints())
                .containsEntry(Characteristic.SAFETY, 0);
        h.advance(Duration.ofDays(1));
        var view = h.getCharacteristics.characteristics(PLAYER);
        assertThat(view.trainingPoints()).containsEntry(Characteristic.SAFETY, 20)
                .containsEntry(Characteristic.RELIABILITY, 10);
        assertThat(view.values().of(Characteristic.SAFETY)).isEqualTo(520);
    }
}
