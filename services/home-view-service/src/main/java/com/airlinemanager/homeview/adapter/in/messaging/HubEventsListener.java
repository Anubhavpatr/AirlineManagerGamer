package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.HubOpenedFact;
import com.airlinemanager.homeview.application.port.in.ProjectHubUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.Iata;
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

/**
 * Projects {@code network.hub.events.v1} into the Home screen's hubs (ADR 0014): HubOpened v1
 * shows a hub. HubPurchaseCancelled (the hub never opened) and every other type are ignored.
 */
@Component
class HubEventsListener {

    private static final Logger log = LoggerFactory.getLogger(HubEventsListener.class);
    private static final Set<String> HANDLED = Set.of(NetworkEvents.HUB_OPENED);

    /** Our reading of {@code network.HubOpened} v1; {@code runwayCategory}, {@code free}, {@code price} are not needed. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record HubOpenedV1(String hubId, String playerId, String iata, Double latitude, Double longitude) {
    }

    private final ProjectHubUseCase projectHub;
    private final EnvelopeReader reader;

    HubEventsListener(ProjectHubUseCase projectHub, EnvelopeReader reader) {
        this.projectHub = projectHub;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-hub-events", topics = NetworkEvents.HUB_TOPIC)
    void onHubEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        HubOpenedV1 p = reader.payload(envelope, HubOpenedV1.class);
        HomeHub hub = new HomeHub(HubId.of(p.hubId()), PlayerId.of(p.playerId()), new Iata(p.iata()),
                new Coordinates(degrees(p.latitude(), "latitude"), degrees(p.longitude(), "longitude")));
        ProjectionOutcome outcome = projectHub.hubOpened(new HubOpenedFact(envelope.eventId(), envelope.occurredAt(), hub));
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), envelope.aggregateId(), outcome);
    }

    private static double degrees(Double value, String field) {
        if (value == null) {
            throw new UnprocessableEventException("HubOpened without " + field);
        }
        return value;
    }
}
