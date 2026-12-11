package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.FleetEventFact;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.service.GetHomeFleetService;
import com.airlinemanager.homeview.application.service.ProjectFleetService;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Fleet events → Home fleet counters: delivered, assigned, unassigned, duplicate, replay, clamp, stale. */
class ProjectFleetServiceTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");

    final InMemoryHomeFleetRepository fleets = new InMemoryHomeFleetRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectFleetService service = new ProjectFleetService(fleets, inbox);
    final GetHomeFleetService query = new GetHomeFleetService(fleets);
    final PlayerId player = new PlayerId(UUID.randomUUID());

    FleetEventFact fact(Instant at) {
        return fact(UUID.randomUUID(), at);
    }

    FleetEventFact fact(UUID eventId, Instant at) {
        return new FleetEventFact(eventId, at, player, UUID.randomUUID());
    }

    HomeFleet fleet() {
        return query.getFleet(player).orElseThrow();
    }

    @Test
    void noFleetUntilTheFirstEvent() {
        assertThat(query.getFleet(player)).isEmpty();
    }

    @Test
    void deliveredAddsAnUnassignedAircraft() {
        assertThat(service.aircraftDelivered(fact(T0))).isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(fleet().unassignedCount()).isEqualTo(1);
        assertThat(fleets.locks).containsExactly(player);
    }

    @Test
    void assignedThenUnassigned() {
        service.aircraftDelivered(fact(T0));
        service.aircraftDelivered(fact(T0.plusSeconds(1)));

        assertThat(service.aircraftAssigned(fact(T0.plusSeconds(2)))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(fleet().unassignedCount()).isEqualTo(1);

        assertThat(service.aircraftUnassigned(fact(T0.plusSeconds(3)))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(fleet().aircraftCount()).isEqualTo(2);
        assertThat(fleet().unassignedCount()).isEqualTo(2);
    }

    @Test
    void reassignIsUnassignedThenAssignedAndLeavesTheCountUnchanged() {
        service.aircraftDelivered(fact(T0));
        service.aircraftAssigned(fact(T0.plusSeconds(1)));

        service.aircraftUnassigned(fact(T0.plusSeconds(2)));
        service.aircraftAssigned(fact(T0.plusSeconds(2)));

        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(fleet().unassignedCount()).isZero();
    }

    @Test
    void aDuplicateEventIdChangesNothingAndDoesNotLock() {
        UUID eventId = UUID.randomUUID();
        service.aircraftDelivered(fact(eventId, T0));
        int saves = fleets.saves;

        assertThat(service.aircraftDelivered(fact(eventId, T0))).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(service.aircraftAssigned(fact(eventId, T0.plusSeconds(1)))).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);

        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(fleet().unassignedCount()).isEqualTo(1);
        assertThat(fleets.saves).isEqualTo(saves);
        assertThat(fleets.locks).hasSize(1);
    }

    @Test
    void aReplayedHistoryWithTheSameEventIdsCountsOnce() {
        UUID delivered = UUID.randomUUID();
        UUID assigned = UUID.randomUUID();
        for (int round = 0; round < 3; round++) {
            service.aircraftDelivered(fact(delivered, T0));
            service.aircraftAssigned(fact(assigned, T0.plusSeconds(1)));
        }

        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(fleet().unassignedCount()).isZero();
    }

    @Test
    void anOlderEventWithANewIdStillCounts() {
        service.aircraftDelivered(fact(T0.plusSeconds(10)));

        assertThat(service.aircraftDelivered(fact(T0))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(fleet().aircraftCount()).isEqualTo(2);
    }

    @Test
    void anAssignBeforeAnyDeliveryIsClampedAtZero() {
        assertThat(service.aircraftAssigned(fact(T0))).isEqualTo(ProjectionOutcome.CLAMPED);

        assertThat(fleet().aircraftCount()).isZero();
        assertThat(fleet().unassignedCount()).isZero();
    }

    @Test
    void anUnassignOfAnUnassignedAircraftIsClampedAtTheAircraftCount() {
        service.aircraftDelivered(fact(T0));

        assertThat(service.aircraftUnassigned(fact(T0.plusSeconds(1)))).isEqualTo(ProjectionOutcome.CLAMPED);
        assertThat(fleet().unassignedCount()).isEqualTo(1);
    }

    @Test
    void playersAreCountedSeparately() {
        PlayerId other = new PlayerId(UUID.randomUUID());
        service.aircraftDelivered(fact(T0));
        service.aircraftDelivered(new FleetEventFact(UUID.randomUUID(), T0, other, UUID.randomUUID()));
        service.aircraftDelivered(new FleetEventFact(UUID.randomUUID(), T0, other, UUID.randomUUID()));

        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(query.getFleet(other).orElseThrow().aircraftCount()).isEqualTo(2);
    }
}
