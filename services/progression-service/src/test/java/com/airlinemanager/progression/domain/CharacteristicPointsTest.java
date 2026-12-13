package com.airlinemanager.progression.domain;

import com.airlinemanager.progression.domain.event.CharacteristicPointsAllocated;
import com.airlinemanager.progression.domain.exception.CharacteristicCapException;
import com.airlinemanager.progression.domain.exception.InvalidCharacteristicException;
import com.airlinemanager.progression.domain.exception.InvalidPointsException;
import com.airlinemanager.progression.domain.exception.PointsUnavailableException;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import com.airlinemanager.progression.domain.model.PlayerId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9 brief, A: the points pool (steps, cap, no take-back). */
class CharacteristicPointsTest {

    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    final CharacteristicPoints points = CharacteristicPoints.empty(new PlayerId(UUID.randomUUID()));

    @Test
    void anAllocationMovesPointsFromThePoolAndPublishesTheNewTotal() {
        points.grant(500);
        points.allocate(Characteristic.COMFORT, 40, NOW);
        points.allocate(Characteristic.COMFORT, 20, NOW);
        assertThat(points.unallocated()).isEqualTo(440);
        assertThat(points.allocated(Characteristic.COMFORT)).isEqualTo(60);
        assertThat(points.pullDomainEvents()).hasSize(2).last()
                .isInstanceOfSatisfying(CharacteristicPointsAllocated.class, e -> {
                    assertThat(e.characteristic()).isEqualTo(Characteristic.COMFORT);
                    assertThat(e.points()).isEqualTo(20);
                    assertThat(e.total()).isEqualTo(60);
                    assertThat(e.unallocated()).isEqualTo(440);
                    assertThat(e.allocatedAt()).isEqualTo(NOW);
                });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -10, 5, 15, 101})
    void pointsAreAllocatedInPositiveStepsOfTen(int amount) {
        points.grant(1_000);
        assertThatThrownBy(() -> points.allocate(Characteristic.EXTRAS, amount, NOW))
                .isInstanceOfSatisfying(InvalidPointsException.class,
                        e -> assertThat(e.code()).isEqualTo("progression.invalid_points"));
    }

    @Test
    void notMoreThanThePool() {
        points.grant(50);
        assertThatThrownBy(() -> points.allocate(Characteristic.RELIABILITY, 60, NOW))
                .isInstanceOfSatisfying(PointsUnavailableException.class,
                        e -> assertThat(e.code()).isEqualTo("progression.points_unavailable"));
        points.allocate(Characteristic.RELIABILITY, 50, NOW);
        assertThat(points.unallocated()).isZero();
    }

    @Test
    void atMostThreeHundredPerCharacteristic() {
        points.grant(1_000);
        points.allocate(Characteristic.VALUE_FOR_MONEY, 290, NOW);
        assertThatThrownBy(() -> points.allocate(Characteristic.VALUE_FOR_MONEY, 20, NOW))
                .isInstanceOfSatisfying(CharacteristicCapException.class,
                        e -> assertThat(e.code()).isEqualTo("progression.characteristic_cap"));
        points.allocate(Characteristic.VALUE_FOR_MONEY, 10, NOW);
        assertThat(points.allocated(Characteristic.VALUE_FOR_MONEY)).isEqualTo(300);
        points.allocate(Characteristic.ONBOARD_EXPERIENCE, 300, NOW);
        assertThat(points.unallocated()).isEqualTo(400);
    }

    @Test
    void safetyAndUnknownNamesTakeNoPoints() {
        assertThatThrownBy(() -> Characteristic.parse("SAFETY")).isInstanceOfSatisfying(
                InvalidCharacteristicException.class,
                e -> assertThat(e.code()).isEqualTo("progression.invalid_characteristic"));
        assertThatThrownBy(() -> Characteristic.parse("LUXURY")).isInstanceOf(InvalidCharacteristicException.class);
        assertThatThrownBy(() -> Characteristic.parse(null)).isInstanceOf(InvalidCharacteristicException.class);
        assertThat(Characteristic.parse("onboard_experience")).isEqualTo(Characteristic.ONBOARD_EXPERIENCE);
    }

    @Test
    void thereIsNoTakeBack() {
        assertThat(CharacteristicPoints.class.getMethods()).noneMatch(m -> m.getName().matches(
                "(?i).*(deallocate|takeBack|release|reset|refund).*"));
    }
}
