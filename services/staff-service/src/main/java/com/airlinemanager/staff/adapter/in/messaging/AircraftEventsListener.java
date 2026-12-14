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

/**
 * Aircraft from {@code fleet.aircraft.events.v1}: {@code AircraftDelivered} v1 brings {@code 3 + ceil(cabinUnits /
 * 30)} jobs ({@code economy}, {@code business}, {@code first}; a missing class counts 0); {@code AircraftSold} v1
 * removes them. Other aircraft events are ignored.
 */
@Component
class AircraftEventsListener {

    private static final Logger log = LoggerFactory.getLogger(AircraftEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.AIRCRAFT_DELIVERED, ConsumedTopics.AIRCRAFT_SOLD);

    /** Our reading of {@code fleet.AircraftDelivered} v1 and {@code fleet.AircraftSold} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AircraftEventV1(String aircraftId, String playerId, Integer economy, Integer business, Integer first) {
    }

    private final RecordAssetUseCase record;
    private final EnvelopeReader reader;

    AircraftEventsListener(RecordAssetUseCase record, EnvelopeReader reader) {
        this.record = record;
        this.reader = reader;
    }

    @KafkaListener(id = "staff-aircraft-events", idIsGroup = false, topics = ConsumedTopics.AIRCRAFT_EVENTS)
    void onAircraftEvent(ConsumerRecord<String, String> consumerRecord) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(consumerRecord.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        AircraftEventV1 p = reader.payload(envelope, AircraftEventV1.class);
        RecordAssetUseCase.Outcome outcome;
        if (ConsumedTopics.AIRCRAFT_DELIVERED.equals(envelope.eventType())) {
            int economy = seats(p.economy());
            int business = seats(p.business());
            int first = seats(p.first());
            outcome = record.assetOpened(Facts.asset(envelope, p.playerId(), AssetKind.AIRCRAFT, p.aircraftId(),
                    "aircraftId", JobRules.aircraftJobs(economy, business, first)));
        } else {
            outcome = record.assetRemoved(Facts.asset(envelope, p.playerId(), AssetKind.AIRCRAFT, p.aircraftId(),
                    "aircraftId", 0));
        }
        log.info("{} {} aircraft {} of player {}: {}", envelope.eventType(), envelope.eventId(), p.aircraftId(),
                p.playerId(), outcome);
    }

    private static int seats(Integer value) {
        if (value == null) {
            return 0;
        }
        if (value < 0) {
            throw new UnprocessableEventException("AircraftDelivered with negative seats");
        }
        return value;
    }
}
