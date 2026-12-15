package com.airlinemanager.cargo.adapter.in.messaging;

import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.RouteClosedFact;
import com.airlinemanager.cargo.application.port.in.RouteOpenedFact;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader.required;

/**
 * Cargo markets from {@code network.route.events.v1}: RouteOpened v1 opens one (a missing market size counts as 5, as
 * in operations), RouteClosed v1 closes it. Other route events are ignored.
 */
@Component
class RouteEventsListener {

    private static final Logger log = LoggerFactory.getLogger(RouteEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.ROUTE_OPENED, ConsumedTopics.ROUTE_CLOSED);

    /** Our reading of {@code network.RouteOpened} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteOpenedV1(String routeId, String playerId, String from, String to, Long distanceKm,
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

    @KafkaListener(id = "cargo-route-events", idIsGroup = false, topics = ConsumedTopics.ROUTE_EVENTS)
    void onRouteEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        if (ConsumedTopics.ROUTE_OPENED.equals(envelope.eventType())) {
            RouteOpenedV1 p = reader.payload(envelope, RouteOpenedV1.class);
            var outcome = replicate.routeOpened(new RouteOpenedFact(envelope.eventId(), envelope.occurredAt(),
                    RouteId.of(required(p.routeId(), "RouteOpened.routeId")),
                    PlayerId.of(required(p.playerId(), "RouteOpened.playerId")),
                    Iata.parse(required(p.from(), "RouteOpened.from")), Iata.parse(required(p.to(), "RouteOpened.to")),
                    new CargoTerms(required(p.distanceKm(), "RouteOpened.distanceKm"),
                            MarketSize.orDefault(p.fromMarketSize()), MarketSize.orDefault(p.toMarketSize()))));
            log.info("{} {} for route {}: {}", envelope.eventType(), envelope.eventId(), p.routeId(), outcome);
        } else {
            RouteClosedV1 p = reader.payload(envelope, RouteClosedV1.class);
            var outcome = replicate.routeClosed(new RouteClosedFact(envelope.eventId(),
                    RouteId.of(required(p.routeId(), "RouteClosed.routeId")),
                    PlayerId.of(required(p.playerId(), "RouteClosed.playerId"))));
            log.info("{} {} for route {}: {}", envelope.eventType(), envelope.eventId(), p.routeId(), outcome);
        }
    }
}
