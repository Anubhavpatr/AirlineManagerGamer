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

/** Hubs from {@code network.hub.events.v1}: {@code HubOpened} v1 brings {@value JobRules#HUB_JOBS} jobs (hubs never close). */
@Component
class HubEventsListener {

    private static final Logger log = LoggerFactory.getLogger(HubEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.HUB_OPENED);

    /** Our reading of {@code network.HubOpened} v1: only the ids. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record HubOpenedV1(String hubId, String playerId) {
    }

    private final RecordAssetUseCase record;
    private final EnvelopeReader reader;

    HubEventsListener(RecordAssetUseCase record, EnvelopeReader reader) {
        this.record = record;
        this.reader = reader;
    }

    @KafkaListener(id = "staff-hub-events", idIsGroup = false, topics = ConsumedTopics.HUB_EVENTS)
    void onHubEvent(ConsumerRecord<String, String> consumerRecord) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(consumerRecord.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        HubOpenedV1 p = reader.payload(envelope, HubOpenedV1.class);
        var outcome = record.assetOpened(Facts.asset(envelope, p.playerId(), AssetKind.HUB, p.hubId(), "hubId",
                JobRules.hubJobs()));
        log.info("{} {} hub {} of player {}: {}", envelope.eventType(), envelope.eventId(), p.hubId(), p.playerId(),
                outcome);
    }
}
