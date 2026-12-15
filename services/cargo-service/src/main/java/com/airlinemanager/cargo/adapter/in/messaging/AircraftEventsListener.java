package com.airlinemanager.cargo.adapter.in.messaging;

import com.airlinemanager.cargo.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.cargo.application.port.in.FreighterAssignedFact;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.WeeklyDepartures;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

import static com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader.required;

/**
 * Freighter segments from {@code fleet.aircraft.events.v1}: AircraftAssigned v1 with {@code cargoTonnes} > 0 opens
 * one, AircraftUnassigned v1 closes the aircraft's open one. Assignments with {@code cargoTonnes} 0 or absent
 * (passenger aircraft) and other aircraft events are ignored.
 */
@Component
class AircraftEventsListener {

    private static final Logger log = LoggerFactory.getLogger(AircraftEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.AIRCRAFT_ASSIGNED,
            ConsumedTopics.AIRCRAFT_UNASSIGNED);

    /** Our reading of {@code fleet.AircraftAssigned} v1; {@code cargoTonnes} since round 13. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AircraftAssignedV1(String aircraftId, String playerId, String routeId, Integer cargoTonnes,
                              List<Integer> departures, Integer roundTripMinutes) {
    }

    /** Our reading of {@code fleet.AircraftUnassigned} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AircraftUnassignedV1(String aircraftId) {
    }

    private final ReplicateFreightersUseCase replicate;
    private final EnvelopeReader reader;

    AircraftEventsListener(ReplicateFreightersUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "cargo-aircraft-events", idIsGroup = false, topics = ConsumedTopics.AIRCRAFT_EVENTS)
    void onAircraftEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        if (ConsumedTopics.AIRCRAFT_ASSIGNED.equals(envelope.eventType())) {
            AircraftAssignedV1 p = reader.payload(envelope, AircraftAssignedV1.class);
            if (p.cargoTonnes() == null || p.cargoTonnes() == 0) {
                return;
            }
            var outcome = replicate.freighterAssigned(new FreighterAssignedFact(envelope.eventId(),
                    envelope.occurredAt(), AircraftId.of(required(p.aircraftId(), "AircraftAssigned.aircraftId")),
                    PlayerId.of(required(p.playerId(), "AircraftAssigned.playerId")),
                    RouteId.of(required(p.routeId(), "AircraftAssigned.routeId")), p.cargoTonnes(),
                    WeeklyDepartures.of(required(p.departures(), "AircraftAssigned.departures")),
                    p.roundTripMinutes()));
            log.info("{} {} for freighter {}: {}", envelope.eventType(), envelope.eventId(), p.aircraftId(), outcome);
        } else {
            AircraftUnassignedV1 p = reader.payload(envelope, AircraftUnassignedV1.class);
            var outcome = replicate.aircraftUnassigned(new AircraftUnassignedFact(envelope.eventId(),
                    envelope.occurredAt(), AircraftId.of(required(p.aircraftId(), "AircraftUnassigned.aircraftId"))));
            log.debug("{} {} for aircraft {}: {}", envelope.eventType(), envelope.eventId(), p.aircraftId(), outcome);
        }
    }
}
