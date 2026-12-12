package com.airlinemanager.homeview.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.HomeFleet.Change;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 6 (ADR 0020): aircraft on order and sold aircraft in the Home fleet counters. */
class HomeFleetOnOrderTest {

    static final PlayerId ID = new PlayerId(UUID.randomUUID());
    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");

    @Test
    void scheduledThenDeliveredMovesAnAircraftFromOnOrderIntoTheFleet() {
        HomeFleet fleet = HomeFleet.empty(ID);

        assertThat(fleet.aircraftDeliveryScheduled(T0)).isEqualTo(Change.APPLIED);
        assertThat(fleet.aircraftDeliveryScheduled(T0.plusSeconds(1))).isEqualTo(Change.APPLIED);
        assertThat(fleet.onOrderCount()).isEqualTo(2);
        assertThat(fleet.aircraftCount()).isZero();

        assertThat(fleet.aircraftDelivered(T0.plusSeconds(600))).isEqualTo(Change.APPLIED);
        assertThat(fleet.onOrderCount()).isEqualTo(1);
        assertThat(fleet.aircraftCount()).isEqualTo(1);
        assertThat(fleet.unassignedCount()).isEqualTo(1);
        assertThat(fleet.eventAt()).contains(T0.plusSeconds(600));
    }

    @Test
    void aDeliveryWithoutAScheduleNeverTakesOnOrderBelowZeroAndIsNotAClamp() {
        HomeFleet fleet = HomeFleet.empty(ID);

        assertThat(fleet.aircraftDelivered(T0)).isEqualTo(Change.APPLIED); // paid before round 6

        assertThat(fleet.onOrderCount()).isZero();
        assertThat(fleet.aircraftCount()).isEqualTo(1);
    }

    @Test
    void soldRemovesAnUnassignedAircraft() {
        HomeFleet fleet = HomeFleet.restore(ID, 3, 2, 1, T0);

        assertThat(fleet.aircraftSold(T0.plusSeconds(1))).isEqualTo(Change.APPLIED);

        assertThat(fleet.aircraftCount()).isEqualTo(2);
        assertThat(fleet.unassignedCount()).isEqualTo(1);
        assertThat(fleet.onOrderCount()).isEqualTo(1);
    }

    @Test
    void aSaleSeenWithoutItsDeliveryIsClampedAtZero() {
        HomeFleet fleet = HomeFleet.empty(ID);

        assertThat(fleet.aircraftSold(T0)).isEqualTo(Change.CLAMPED);

        assertThat(fleet.aircraftCount()).isZero();
        assertThat(fleet.unassignedCount()).isZero();
    }

    @Test
    void restoreRejectsANegativeOnOrderAndOldRowsStartAtZero() {
        assertThatThrownBy(() -> HomeFleet.restore(ID, 0, 0, -1, T0)).isInstanceOf(InvariantViolationException.class);
        assertThat(HomeFleet.restore(ID, 2, 1, T0).onOrderCount()).isZero();
    }
}
