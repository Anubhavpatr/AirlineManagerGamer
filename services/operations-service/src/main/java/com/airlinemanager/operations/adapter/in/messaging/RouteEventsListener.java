package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.operations.application.port.in.RouteClosedFact;
import com.airlinemanager.operations.application.port.in.RouteOpenedFact;
import com.airlinemanager.operations.domain.model.HubId;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * Route markets from {@code network.route.events.v1}: RouteOpened v1 opens a market (sizes missing on
 * routes from before round 7 count as 5), RouteClosed v1 closes it. Other route events are ignored.
 */
@Component
class RouteEventsListener {

    private static final Logger log = LoggerFactory.getLogger(RouteEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.ROUTE_OPENED, ConsumedTopics.ROUTE_CLOSED);

    /** Our reading of {@code network.RouteOpened} v1, with the round 4 {@code hubId} and round 7 sizes (optional). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteOpenedV1(String routeId, String playerId, String from, String to, Long distanceKm, String hubId,
                         Integer fromMarketSize, Integer toMarketSize) {
    }

    /** Our reading of {@code network.RouteClosed} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteClosedV1(String routeId, String playerId) {
    }

    private final ReplicateRoutesUseCase replicate;
    private final EnvelopeReader reader;

    RouteEventsListener(ReplicateRoutesUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-route-events", idIsGroup = false, topics = ConsumedTopics.ROUTE_EVENTS)
    void onRouteEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ReplicateRoutesUseCase.Outcome outcome;
        if (ConsumedTopics.ROUTE_OPENED.equals(envelope.eventType())) {
            RouteOpenedV1 p = reader.payload(envelope, RouteOpenedV1.class);
            long distanceKm = required(p.distanceKm(), "RouteOpened.distanceKm");
            if (distanceKm < 0) {
                throw new UnprocessableEventException("RouteOpened with a negative distance");
            }
            if (p.fromMarketSize() == null || p.toMarketSize() == null) {
                log.info("RouteOpened {} for route {} has no market sizes (route from before round 7): size 5 used",
                        envelope.eventId(), p.routeId());
            }
            outcome = replicate.routeOpened(new RouteOpenedFact(envelope.eventId(), envelope.occurredAt(),
                    RouteId.of(required(p.routeId(), "RouteOpened.routeId")),
                    PlayerId.of(required(p.playerId(), "RouteOpened.playerId")),
                    p.hubId() == null || p.hubId().isBlank() ? null : HubId.of(p.hubId()),
                    Iata.parse(required(p.from(), "RouteOpened.from")), Iata.parse(required(p.to(), "RouteOpened.to")),
                    distanceKm, MarketSize.orDefault(p.fromMarketSize()), MarketSize.orDefault(p.toMarketSize())));
            log.info("{} {} for route {}: {}", envelope.eventType(), envelope.eventId(), p.routeId(), outcome);
        } else {
            RouteClosedV1 p = reader.payload(envelope, RouteClosedV1.class);
            outcome = replicate.routeClosed(new RouteClosedFact(envelope.eventId(), envelope.occurredAt(),
                    RouteId.of(required(p.routeId(), "RouteClosed.routeId")),
                    PlayerId.of(required(p.playerId(), "RouteClosed.playerId"))));
            log.info("{} {} for route {}: {}", envelope.eventType(), envelope.eventId(), p.routeId(), outcome);
        }
    }
}
