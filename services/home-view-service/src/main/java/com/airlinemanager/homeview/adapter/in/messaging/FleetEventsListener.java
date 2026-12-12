package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.application.port.in.FleetEventFact;
import com.airlinemanager.homeview.application.port.in.ProjectFleetUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

/**
 * Projects {@code fleet.aircraft.events.v1} into the Home screen's fleet counters (ADR 0012):
 * AircraftDelivered, AircraftAssigned and AircraftUnassigned v1, and since round 6 (ADR 0020)
 * AircraftDeliveryScheduled and AircraftSold v1. Every other aircraft event (AircraftOrdered,
 * AircraftOrderCancelled, MaintenanceCheckCompleted, future ones) is ignored.
 */
@Component
class FleetEventsListener {

    private static final Logger log = LoggerFactory.getLogger(FleetEventsListener.class);
    private static final Set<String> HANDLED = Set.of(
            FleetEvents.AIRCRAFT_DELIVERED, FleetEvents.AIRCRAFT_ASSIGNED, FleetEvents.AIRCRAFT_UNASSIGNED,
            FleetEvents.AIRCRAFT_DELIVERY_SCHEDULED, FleetEvents.AIRCRAFT_SOLD);

    /**
     * Our reading of the handled v1 payloads: only {@code aircraftId} and {@code playerId} are needed
     * (model, cabin, route, rotations, reason, due time and value are not shown on Home).
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AircraftEventV1(String aircraftId, String playerId) {
    }

    private final ProjectFleetUseCase projectFleet;
    private final EnvelopeReader reader;

    FleetEventsListener(ProjectFleetUseCase projectFleet, EnvelopeReader reader) {
        this.projectFleet = projectFleet;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-fleet-events", topics = FleetEvents.AIRCRAFT_TOPIC)
    void onAircraftEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        AircraftEventV1 p = reader.payload(envelope, AircraftEventV1.class);
        FleetEventFact fact = new FleetEventFact(envelope.eventId(), envelope.occurredAt(),
                PlayerId.of(p.playerId()), aircraftId(p.aircraftId()));
        ProjectionOutcome outcome = switch (envelope.eventType()) {
            case FleetEvents.AIRCRAFT_DELIVERED -> projectFleet.aircraftDelivered(fact);
            case FleetEvents.AIRCRAFT_ASSIGNED -> projectFleet.aircraftAssigned(fact);
            case FleetEvents.AIRCRAFT_DELIVERY_SCHEDULED -> projectFleet.aircraftDeliveryScheduled(fact);
            case FleetEvents.AIRCRAFT_SOLD -> projectFleet.aircraftSold(fact);
            default -> projectFleet.aircraftUnassigned(fact);
        };
        if (outcome == ProjectionOutcome.CLAMPED) {
            log.warn("{} {} (aircraft {}) for player {} would take a fleet counter out of range; clamped",
                    envelope.eventType(), envelope.eventId(), fact.aircraftId(), fact.playerId());
        } else {
            log.info("{} {} (aircraft {}) for player {}: {}", envelope.eventType(), envelope.eventId(),
                    fact.aircraftId(), fact.playerId(), outcome);
        }
    }

    private static UUID aircraftId(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException("home.invalid_aircraft_id", "Aircraft id must be a UUID");
        }
    }
}
