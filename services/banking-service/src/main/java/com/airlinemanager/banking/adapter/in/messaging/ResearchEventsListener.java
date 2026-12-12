package com.airlinemanager.banking.adapter.in.messaging;

import com.airlinemanager.banking.application.port.in.ReplicateUnlockedBanksUseCase;
import com.airlinemanager.banking.application.port.in.ResearchCompletedFact;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.airlinemanager.banking.adapter.in.messaging.EnvelopeReader.required;

/**
 * Unlocked banks from {@code research.research.events.v1} (brief section A): {@code ResearchCompleted} v1
 * {@code BANK_UNLOCK} effects. Other research events ({@code ResearchStarted}) and other effect kinds
 * are ignored; {@code effects}, {@code ref} and {@code value} may be absent or {@code null}.
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /**
     * Our reading of {@code research.ResearchCompleted} v1: {@code playerId} is required; everything else
     * is optional ({@code track}, {@code level}, {@code completedAt} are not needed here).
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, String track, Integer level, String completedAt,
                               List<EffectV1> effects) {
    }

    /** One effect; {@code value} is read leniently (a number, or nothing). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EffectV1(String kind, String ref, JsonNode value) {

        Long longValue() {
            return value != null && value.isNumber() ? value.asLong() : null;
        }
    }

    private final ReplicateUnlockedBanksUseCase replicate;
    private final EnvelopeReader reader;

    ResearchEventsListener(ReplicateUnlockedBanksUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "banking-research-events", idIsGroup = false, topics = ConsumedTopics.RESEARCH_EVENTS)
    void onResearchEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ResearchCompletedV1 p = reader.payload(envelope, ResearchCompletedV1.class);
        var outcome = replicate.researchCompleted(fact(envelope, p));
        log.info("{} {} ({}) for player {}: {}", envelope.eventType(), envelope.eventId(), p.researchId(),
                p.playerId(), outcome);
    }

    static ResearchCompletedFact fact(EventEnvelope envelope, ResearchCompletedV1 p) {
        List<ResearchCompletedFact.Effect> effects = p.effects() == null ? List.of()
                : p.effects().stream().filter(Objects::nonNull)
                        .map(e -> new ResearchCompletedFact.Effect(e.kind(), e.ref(), e.longValue())).toList();
        return new ResearchCompletedFact(envelope.eventId(), envelope.occurredAt(),
                PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId")), p.researchId(), effects);
    }
}
