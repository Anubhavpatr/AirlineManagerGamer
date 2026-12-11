package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.ProjectRouteUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RouteClosedFact;
import com.airlinemanager.homeview.application.port.in.RouteOpenedFact;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Projects {@code network.route.events.v1} into the Home screen's routes: RouteOpened v1 shows a
 * route, RouteClosed v1 removes it. Other route events (RouteOpeningRequested,
 * RouteOpeningCancelled: the route never became active) are ignored.
 */
@Component
class RouteEventsListener {

    private static final Logger log = LoggerFactory.getLogger(RouteEventsListener.class);
    private static final Set<String> HANDLED = Set.of(NetworkEvents.ROUTE_OPENED, NetworkEvents.ROUTE_CLOSED);

    /** Our reading of {@code network.RouteOpened} v1; {@code distanceKm} is not needed. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteOpenedV1(String routeId, String playerId, String from, String to,
                         Double fromLat, Double fromLon, Double toLat, Double toLon) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteClosedV1(String routeId, String playerId) {
    }

    private final ProjectRouteUseCase projectRoute;
    private final EnvelopeReader reader;

    RouteEventsListener(ProjectRouteUseCase projectRoute, EnvelopeReader reader) {
        this.projectRoute = projectRoute;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-route-events", topics = NetworkEvents.ROUTE_TOPIC)
    void onRouteEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ProjectionOutcome outcome;
        if (NetworkEvents.ROUTE_OPENED.equals(envelope.eventType())) {
            RouteOpenedV1 p = reader.payload(envelope, RouteOpenedV1.class);
            HomeRoute route = new HomeRoute(RouteId.of(p.routeId()), PlayerId.of(p.playerId()),
                    new Iata(p.from()), new Iata(p.to()),
                    new Coordinates(degrees(p.fromLat(), "fromLat"), degrees(p.fromLon(), "fromLon")),
                    new Coordinates(degrees(p.toLat(), "toLat"), degrees(p.toLon(), "toLon")));
            outcome = projectRoute.routeOpened(new RouteOpenedFact(envelope.eventId(), envelope.occurredAt(), route));
        } else {
            RouteClosedV1 p = reader.payload(envelope, RouteClosedV1.class);
            outcome = projectRoute.routeClosed(new RouteClosedFact(envelope.eventId(), envelope.occurredAt(),
                    RouteId.of(p.routeId()), PlayerId.of(p.playerId())));
        }
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), envelope.aggregateId(), outcome);
    }

    private static double degrees(Double value, String field) {
        if (value == null) {
            throw new UnprocessableEventException("RouteOpened without " + field);
        }
        return value;
    }
}
