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

class HomeFleetTest {

    static final PlayerId ID = new PlayerId(UUID.randomUUID());
    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");

    @Test
    void startsEmpty() {
        HomeFleet fleet = HomeFleet.empty(ID);
        assertThat(fleet.aircraftCount()).isZero();
        assertThat(fleet.unassignedCount()).isZero();
        assertThat(fleet.eventAt()).isEmpty();
    }

    @Test
    void deliveredAddsAnUnassignedAircraft() {
        HomeFleet fleet = HomeFleet.empty(ID);
        assertThat(fleet.aircraftDelivered(T0)).isEqualTo(Change.APPLIED);
        assertThat(fleet.aircraftDelivered(T0.plusSeconds(1))).isEqualTo(Change.APPLIED);
        assertThat(fleet.aircraftCount()).isEqualTo(2);
        assertThat(fleet.unassignedCount()).isEqualTo(2);
        assertThat(fleet.eventAt()).contains(T0.plusSeconds(1));
    }

    @Test
    void assignedAndUnassignedMoveTheUnassignedCountOnly() {
        HomeFleet fleet = HomeFleet.restore(ID, 3, 2, T0);
        assertThat(fleet.aircraftAssigned(T0.plusSeconds(1))).isEqualTo(Change.APPLIED);
        assertThat(fleet.unassignedCount()).isEqualTo(1);
        assertThat(fleet.aircraftUnassigned(T0.plusSeconds(2))).isEqualTo(Change.APPLIED);
        assertThat(fleet.unassignedCount()).isEqualTo(2);
        assertThat(fleet.aircraftCount()).isEqualTo(3);
    }

    @Test
    void reassignAtTheSameInstantNetsToZero() {
        HomeFleet fleet = HomeFleet.restore(ID, 2, 1, T0);
        assertThat(fleet.aircraftUnassigned(T0.plusSeconds(5))).isEqualTo(Change.APPLIED);
        assertThat(fleet.aircraftAssigned(T0.plusSeconds(5))).isEqualTo(Change.APPLIED); // equal times apply
        assertThat(fleet.unassignedCount()).isEqualTo(1);
    }

    @Test
    void assignedBelowZeroIsClamped() {
        HomeFleet fleet = HomeFleet.empty(ID);
        assertThat(fleet.aircraftAssigned(T0)).isEqualTo(Change.CLAMPED);
        assertThat(fleet.unassignedCount()).isZero();
        assertThat(fleet.eventAt()).contains(T0);
    }

    @Test
    void unassignedAboveTheAircraftCountIsClamped() {
        HomeFleet fleet = HomeFleet.restore(ID, 1, 1, T0);
        assertThat(fleet.aircraftUnassigned(T0.plusSeconds(1))).isEqualTo(Change.CLAMPED);
        assertThat(fleet.unassignedCount()).isEqualTo(1);
    }

    @Test
    void anOlderEventOfAnotherAircraftStillCountsAndKeepsTheLatestEventAt() {
        // Another aircraft's transaction committed later than its occurredAt: it must still count.
        HomeFleet fleet = HomeFleet.restore(ID, 1, 1, T0);
        assertThat(fleet.aircraftDelivered(T0.minusSeconds(1))).isEqualTo(Change.APPLIED);
        assertThat(fleet.aircraftCount()).isEqualTo(2);
        assertThat(fleet.unassignedCount()).isEqualTo(2);
        assertThat(fleet.eventAt()).contains(T0);
    }

    @Test
    void invariants() {
        assertThatThrownBy(() -> HomeFleet.restore(ID, -1, 0, T0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HomeFleet.restore(ID, 1, 2, T0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "home.invalid_fleet");
        assertThatThrownBy(() -> HomeFleet.restore(ID, 1, 1, null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HomeFleet.empty(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HomeFleet.empty(ID).aircraftDelivered(null)).isInstanceOf(InvariantViolationException.class);
    }
}
