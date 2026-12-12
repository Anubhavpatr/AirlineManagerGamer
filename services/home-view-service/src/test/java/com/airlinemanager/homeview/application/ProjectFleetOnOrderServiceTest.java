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

/** Round 6 (ADR 0020): AircraftDeliveryScheduled and AircraftSold through the inbox and the player lock. */
class ProjectFleetOnOrderServiceTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");

    final InMemoryHomeFleetRepository fleets = new InMemoryHomeFleetRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectFleetService service = new ProjectFleetService(fleets, inbox);
    final GetHomeFleetService query = new GetHomeFleetService(fleets);
    final PlayerId player = new PlayerId(UUID.randomUUID());

    FleetEventFact fact(Instant at) {
        return new FleetEventFact(UUID.randomUUID(), at, player, UUID.randomUUID());
    }

    HomeFleet fleet() {
        return query.getFleet(player).orElseThrow();
    }

    @Test
    void buyDeliverAndSell() {
        assertThat(service.aircraftDeliveryScheduled(fact(T0))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(fleet().onOrderCount()).isEqualTo(1);
        assertThat(fleet().aircraftCount()).isZero();

        assertThat(service.aircraftDelivered(fact(T0.plusSeconds(600)))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(fleet().onOrderCount()).isZero();
        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(fleet().unassignedCount()).isEqualTo(1);

        assertThat(service.aircraftSold(fact(T0.plusSeconds(700)))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(fleet().aircraftCount()).isZero();
        assertThat(fleet().unassignedCount()).isZero();
        assertThat(fleets.locks).containsExactly(player, player, player);
    }

    @Test
    void aDuplicateChangesNothingAndTakesNoLock() {
        FleetEventFact scheduled = fact(T0);
        service.aircraftDeliveryScheduled(scheduled);

        assertThat(service.aircraftDeliveryScheduled(scheduled)).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        FleetEventFact sold = fact(T0.plusSeconds(1));
        service.aircraftSold(sold);
        assertThat(service.aircraftSold(sold)).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);

        assertThat(fleet().onOrderCount()).isEqualTo(1);
        assertThat(fleets.locks).hasSize(2);
    }

    @Test
    void theOnOrderFloorAppliesPerEvent() {
        // One aircraft's schedule always reaches the topic before its delivery (the delivery needs the
        // committed IN_DELIVERY row, and the outbox keeps one key's events in order). A delivery seen
        // first can only be an aircraft paid before round 6: it hits the floor, and a later schedule
        // (another aircraft) counts normally.
        service.aircraftDelivered(fact(T0));
        service.aircraftDeliveryScheduled(fact(T0.plusSeconds(10)));

        assertThat(fleet().aircraftCount()).isEqualTo(1);
        assertThat(fleet().onOrderCount()).isEqualTo(1);
    }
}
