package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.application.port.in.FleetEventFact;
import com.airlinemanager.homeview.application.port.in.ProjectFleetUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parsing of the frozen {@code fleet.aircraft.events.v1} contract, without Kafka or Spring. */
class FleetEventsListenerTest {

    final List<String> calls = new ArrayList<>();
    final List<FleetEventFact> facts = new ArrayList<>();
    ProjectionOutcome outcome = ProjectionOutcome.APPLIED;
    final ProjectFleetUseCase projectFleet = new ProjectFleetUseCase() {
        @Override
        public ProjectionOutcome aircraftDelivered(FleetEventFact fact) {
            return record("delivered", fact);
        }

        @Override
        public ProjectionOutcome aircraftAssigned(FleetEventFact fact) {
            return record("assigned", fact);
        }

        @Override
        public ProjectionOutcome aircraftDeliveryScheduled(FleetEventFact fact) {
            return record("deliveryScheduled", fact);
        }

        @Override
        public ProjectionOutcome aircraftSold(FleetEventFact fact) {
            return record("sold", fact);
        }

        @Override
        public ProjectionOutcome aircraftUnassigned(FleetEventFact fact) {
            return record("unassigned", fact);
        }

        private ProjectionOutcome record(String call, FleetEventFact fact) {
            calls.add(call);
            facts.add(fact);
            return outcome;
        }
    };
    final FleetEventsListener listener = new FleetEventsListener(projectFleet,
            new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    final UUID eventId = UUID.randomUUID();
    final String aircraftId = UUID.randomUUID().toString();
    final String playerId = UUID.randomUUID().toString();
    final String routeId = UUID.randomUUID().toString();

    String event(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"Aircraft","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"fleet-service","payload":%s}
                """.formatted(eventId, type, version, aircraftId, payload);
    }

    String delivered() {
        return """
                {"aircraftId":"%s","playerId":"%s","modelId":"A320","modelName":"Airbus A320neo",
                 "registration":"A6-ABC","economy":150,"business":12,"first":0,"futureField":true}"""
                .formatted(aircraftId, playerId);
    }

    String assigned() {
        return """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":7}"""
                .formatted(aircraftId, playerId, routeId);
    }

    String unassigned() {
        return """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","reason":"ROUTE_CLOSED"}"""
                .formatted(aircraftId, playerId, routeId);
    }

    void receive(String value) throws JsonProcessingException {
        listener.onAircraftEvent(new ConsumerRecord<>(FleetEvents.AIRCRAFT_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void deliveredAssignedAndUnassignedReachTheirUseCase() throws Exception {
        receive(event("fleet.AircraftDelivered", 1, delivered()));
        receive(event("fleet.AircraftAssigned", 1, assigned()));
        receive(event("fleet.AircraftUnassigned", 1, unassigned()));

        assertThat(calls).containsExactly("delivered", "assigned", "unassigned");
        assertThat(facts).allSatisfy(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.occurredAt()).isEqualTo(Instant.parse("2026-12-11T04:14:51Z"));
            assertThat(f.playerId().toString()).isEqualTo(playerId);
            assertThat(f.aircraftId().toString()).isEqualTo(aircraftId);
        });
    }

    @Test
    void deliveryScheduledAndSoldReachTheirUseCase() throws Exception {
        receive(event("fleet.AircraftDeliveryScheduled", 1, """
                {"aircraftId":"%s","playerId":"%s","modelId":"KS-40","registration":"AM-7Q2K",
                 "deliveryDueAt":"2026-12-11T04:24:51Z"}""".formatted(aircraftId, playerId)));
        receive(event("fleet.AircraftSold", 1, """
                {"aircraftId":"%s","playerId":"%s","modelId":"KS-40","registration":"AM-7Q2K","value":960000,
                 "requestId":"%s"}""".formatted(aircraftId, playerId, UUID.randomUUID())));

        assertThat(calls).containsExactly("deliveryScheduled", "sold");
        assertThat(facts).allSatisfy(f -> {
            assertThat(f.playerId().toString()).isEqualTo(playerId);
            assertThat(f.aircraftId().toString()).isEqualTo(aircraftId);
        });
    }

    @Test
    void aClampedOutcomeIsOnlyLogged() throws Exception {
        outcome = ProjectionOutcome.CLAMPED;
        receive(event("fleet.AircraftAssigned", 1, assigned()));

        assertThat(calls).containsExactly("assigned");
    }

    @Test
    void otherAircraftEventsAreIgnored() throws Exception {
        receive(event("fleet.AircraftOrdered", 1, "{\"aircraftId\":\"%s\"}".formatted(aircraftId)));
        receive(event("fleet.AircraftOrderCancelled", 1, "{\"aircraftId\":\"%s\"}".formatted(aircraftId)));
        receive(event("fleet.MaintenanceCheckCompleted", 1, "{\"aircraftId\":\"%s\"}".formatted(aircraftId)));
        receive(event("fleet.SomethingNew", 9, "{}"));

        assertThat(calls).isEmpty();
    }

    @Test
    void anUnknownVersionIsUnprocessable() {
        assertThatThrownBy(() -> receive(event("fleet.AircraftDelivered", 2, delivered())))
                .isInstanceOf(UnprocessableEventException.class);
        assertThat(calls).isEmpty();
    }

    @Test
    void badPayloadsAreNotRetryable() {
        assertThatThrownBy(() -> receive(event("fleet.AircraftDelivered", 1,
                "{\"aircraftId\":\"%s\"}".formatted(aircraftId)))).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("fleet.AircraftAssigned", 1,
                "{\"aircraftId\":\"%s\",\"playerId\":\"nope\"}".formatted(aircraftId))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("fleet.AircraftUnassigned", 1,
                "{\"aircraftId\":\"x\",\"playerId\":\"%s\"}".formatted(playerId))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive("not json")).isInstanceOf(JsonProcessingException.class);
        assertThat(calls).isEmpty();
    }
}
