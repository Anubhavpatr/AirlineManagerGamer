package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.AircraftAssignedFact;
import com.airlinemanager.operations.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;
import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;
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

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * Flown-aircraft segments from {@code fleet.aircraft.events.v1}: AircraftAssigned v1 opens one,
 * AircraftUnassigned v1 closes it; other aircraft events (also AircraftSold: only an unassigned aircraft
 * can be sold) are ignored. An AircraftAssigned without the round 7 supply fields (seats, cruise speed,
 * distance) or without the calendar opens no segment and is logged at WARN. A freighter (round 13 brief U-d:
 * {@code cargoTonnes > 0}) carries no passengers: its assignment is ignored, so its later unassignment finds no
 * segment and changes nothing.
 */
@Component
class AircraftEventsListener {

    private static final Logger log = LoggerFactory.getLogger(AircraftEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.AIRCRAFT_ASSIGNED,
            ConsumedTopics.AIRCRAFT_UNASSIGNED);

    /**
     * Our reading of {@code fleet.AircraftAssigned} v1: {@code departures} (round 6) and {@code economy},
     * {@code business}, {@code first}, {@code cruiseKmh}, {@code roundTripMinutes}, {@code distanceKm}
     * (round 7) are optional; {@code cabinUnits} is read if a producer ever sends it. {@code cargoTonnes} (round
     * 13) above 0 marks a freighter; absent means a passenger aircraft.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AircraftAssignedV1(String aircraftId, String playerId, String routeId, Integer weeklyRotations,
                              List<Integer> departures, Integer economy, Integer business, Integer first,
                              Integer cabinUnits, Integer cruiseKmh, Long roundTripMinutes, Long distanceKm,
                              Integer cargoTonnes) {

        boolean isFreighter() {
            return cargoTonnes != null && cargoTonnes > 0;
        }
    }

    /** Our reading of {@code fleet.AircraftUnassigned} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AircraftUnassignedV1(String aircraftId, String playerId, String routeId, String reason) {
    }

    private final ReplicateFlownAircraftUseCase replicate;
    private final EnvelopeReader reader;

    AircraftEventsListener(ReplicateFlownAircraftUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-aircraft-events", idIsGroup = false, topics = ConsumedTopics.AIRCRAFT_EVENTS)
    void onAircraftEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        if (ConsumedTopics.AIRCRAFT_ASSIGNED.equals(envelope.eventType())) {
            AircraftAssignedV1 p = reader.payload(envelope, AircraftAssignedV1.class);
            if (p.isFreighter()) {
                log.debug("{} {} for aircraft {}: a freighter, ignored", envelope.eventType(), envelope.eventId(),
                        p.aircraftId());
                return;
            }
            AircraftAssignedFact.Supply supply = supply(p);
            if (supply == null) {
                log.warn("{} {} for aircraft {} lacks seats, cruiseKmh, distanceKm or departures: no segment opened",
                        envelope.eventType(), envelope.eventId(), p.aircraftId());
            }
            var outcome = replicate.aircraftAssigned(new AircraftAssignedFact(envelope.eventId(),
                    envelope.occurredAt(), AircraftId.of(required(p.aircraftId(), "AircraftAssigned.aircraftId")),
                    PlayerId.of(required(p.playerId(), "AircraftAssigned.playerId")),
                    RouteId.of(required(p.routeId(), "AircraftAssigned.routeId")), supply));
            log.info("{} {} for aircraft {}: {}", envelope.eventType(), envelope.eventId(), p.aircraftId(), outcome);
        } else {
            AircraftUnassignedV1 p = reader.payload(envelope, AircraftUnassignedV1.class);
            var outcome = replicate.aircraftUnassigned(new AircraftUnassignedFact(envelope.eventId(),
                    envelope.occurredAt(), AircraftId.of(required(p.aircraftId(), "AircraftUnassigned.aircraftId")),
                    PlayerId.of(required(p.playerId(), "AircraftUnassigned.playerId")),
                    RouteId.of(required(p.routeId(), "AircraftUnassigned.routeId"))));
            log.info("{} {} for aircraft {}: {}", envelope.eventType(), envelope.eventId(), p.aircraftId(), outcome);
        }
    }

    /** The supply, or {@code null} when a needed field is missing (or unusable). */
    static AircraftAssignedFact.Supply supply(AircraftAssignedV1 p) {
        if (p.economy() == null || p.business() == null || p.first() == null || p.cruiseKmh() == null
                || p.distanceKm() == null || p.departures() == null || p.cruiseKmh() <= 0 || p.distanceKm() < 0) {
            return null;
        }
        Seats seats = new Seats(p.economy(), p.business(), p.first());
        int cabinUnits = p.cabinUnits() != null ? p.cabinUnits() : seats.cabinUnits();
        Integer roundTrip = p.roundTripMinutes() != null && p.roundTripMinutes() > 0
                && p.roundTripMinutes() <= Integer.MAX_VALUE ? Integer.valueOf(p.roundTripMinutes().intValue()) : null;
        return new AircraftAssignedFact.Supply(seats, cabinUnits, p.cruiseKmh(), p.distanceKm(),
                WeeklyDepartures.of(p.departures()), roundTrip);
    }
}
