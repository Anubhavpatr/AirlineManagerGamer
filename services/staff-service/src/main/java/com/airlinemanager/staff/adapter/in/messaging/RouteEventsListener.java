package com.airlinemanager.staff.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.JobRules;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader.required;

/**
 * Routes from {@code network.route.events.v1}: {@code RouteOpened} v1 brings {@code 6 + floor(distanceKm / 1,500)}
 * jobs ({@code distanceKm} required, not negative); {@code RouteClosed} v1 removes them. Other route events are
 * ignored.
 */
@Component
class RouteEventsListener {

    private static final Logger log = LoggerFactory.getLogger(RouteEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.ROUTE_OPENED, ConsumedTopics.ROUTE_CLOSED);

    /** Our reading of {@code network.RouteOpened} v1 and {@code network.RouteClosed} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteEventV1(String routeId, String playerId, Long distanceKm) {
    }

    private final RecordAssetUseCase record;
    private final EnvelopeReader reader;

    RouteEventsListener(RecordAssetUseCase record, EnvelopeReader reader) {
        this.record = record;
        this.reader = reader;
    }

    @KafkaListener(id = "staff-route-events", idIsGroup = false, topics = ConsumedTopics.ROUTE_EVENTS)
    void onRouteEvent(ConsumerRecord<String, String> consumerRecord) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(consumerRecord.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        RouteEventV1 p = reader.payload(envelope, RouteEventV1.class);
        RecordAssetUseCase.Outcome outcome;
        if (ConsumedTopics.ROUTE_OPENED.equals(envelope.eventType())) {
            long distance = required(p.distanceKm(), "RouteOpened.distanceKm");
            if (distance < 0) {
                throw new UnprocessableEventException("RouteOpened with a negative distanceKm");
            }
            outcome = record.assetOpened(Facts.asset(envelope, p.playerId(), AssetKind.ROUTE, p.routeId(), "routeId",
                    JobRules.routeJobs(distance)));
        } else {
            outcome = record.assetRemoved(Facts.asset(envelope, p.playerId(), AssetKind.ROUTE, p.routeId(), "routeId",
                    0));
        }
        log.info("{} {} route {} of player {}: {}", envelope.eventType(), envelope.eventId(), p.routeId(),
                p.playerId(), outcome);
    }
}
