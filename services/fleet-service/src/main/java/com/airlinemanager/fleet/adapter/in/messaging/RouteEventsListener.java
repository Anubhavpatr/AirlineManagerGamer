package com.airlinemanager.fleet.adapter.in.messaging;

import com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.fleet.application.port.in.RouteClosedFact;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftFromClosedRouteUseCase;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader.required;

/**
 * Keeps the route replica from {@code network.route.events.v1}: RouteOpened v1 adds an active route,
 * RouteClosed v1 closes it and then unassigns every aircraft on it (reason {@code route_closed}).
 * The unassign step runs on every delivery, so a crash between the two steps heals on redelivery.
 */
@Component
class RouteEventsListener {

    private static final Logger log = LoggerFactory.getLogger(RouteEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.ROUTE_OPENED, ConsumedTopics.ROUTE_CLOSED);

    /** Our reading of {@code network.RouteOpened} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteOpenedV1(String routeId, String playerId, String from, String to, Long distanceKm) {
    }

    /** Our reading of {@code network.RouteClosed} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteClosedV1(String routeId, String playerId) {
    }

    private final ReplicateRoutesUseCase replicate;
    private final UnassignAircraftFromClosedRouteUseCase unassign;
    private final EnvelopeReader reader;

    RouteEventsListener(ReplicateRoutesUseCase replicate, UnassignAircraftFromClosedRouteUseCase unassign,
                        EnvelopeReader reader) {
        this.replicate = replicate;
        this.unassign = unassign;
        this.reader = reader;
    }

    @KafkaListener(id = "fleet-route-events", idIsGroup = false, topics = ConsumedTopics.ROUTE_EVENTS)
    void onRouteEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        if (ConsumedTopics.ROUTE_OPENED.equals(envelope.eventType())) {
            RouteOpenedV1 p = reader.payload(envelope, RouteOpenedV1.class);
            long distanceKm = required(p.distanceKm(), "RouteOpened.distanceKm");
            if (distanceKm < 0) {
                throw new UnprocessableEventException("RouteOpened with a negative distance");
            }
            var outcome = replicate.routeOpened(new RouteOpenedFact(envelope.eventId(),
                    RouteId.of(required(p.routeId(), "RouteOpened.routeId")),
                    PlayerId.of(required(p.playerId(), "RouteOpened.playerId")),
                    Iata.parse(required(p.from(), "RouteOpened.from")),
                    Iata.parse(required(p.to(), "RouteOpened.to")), distanceKm));
            log.info("{} {} for route {}: {}", envelope.eventType(), envelope.eventId(), p.routeId(), outcome);
        } else {
            RouteClosedV1 p = reader.payload(envelope, RouteClosedV1.class);
            RouteId routeId = RouteId.of(required(p.routeId(), "RouteClosed.routeId"));
            var outcome = replicate.routeClosed(new RouteClosedFact(envelope.eventId(), routeId,
                    PlayerId.of(required(p.playerId(), "RouteClosed.playerId"))));
            int unassigned = unassign.unassignAll(routeId);
            log.info("{} {} for route {}: {}, {} aircraft unassigned", envelope.eventType(), envelope.eventId(),
                    routeId, outcome, unassigned);
        }
    }
}
