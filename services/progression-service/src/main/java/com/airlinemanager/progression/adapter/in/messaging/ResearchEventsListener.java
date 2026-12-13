package com.airlinemanager.progression.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.progression.application.port.in.GrantCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.ResearchGrantFact;
import com.airlinemanager.progression.domain.model.PlayerId;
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

import static com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader.required;

/**
 * Characteristic points from {@code research.research.events.v1} (round 9 brief, A): the {@code value}s of the
 * {@code CHARACTERISTIC_POINTS} effects of a {@code ResearchCompleted} v1 (points granted). Other effect kinds and
 * other research events are ignored; {@code effects}, {@code ref} and {@code value} may be absent or {@code null}.
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /** Our reading of {@code research.ResearchCompleted} v1: {@code playerId} and {@code researchId} are needed. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, List<EffectV1> effects) {
    }

    /** One effect; {@code value} is read leniently (a number, or nothing). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EffectV1(String kind, JsonNode value) {

        long points() {
            return ConsumedTopics.CHARACTERISTIC_POINTS.equals(kind) && value != null && value.isIntegralNumber()
                    && value.asLong() > 0 ? value.asLong() : 0;
        }
    }

    private final GrantCharacteristicPointsUseCase grant;
    private final EnvelopeReader reader;

    ResearchEventsListener(GrantCharacteristicPointsUseCase grant, EnvelopeReader reader) {
        this.grant = grant;
        this.reader = reader;
    }

    @KafkaListener(id = "progression-research-events", idIsGroup = false, topics = ConsumedTopics.RESEARCH_EVENTS)
    void onResearchEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ResearchCompletedV1 p = reader.payload(envelope, ResearchCompletedV1.class);
        long points = p.effects() == null ? 0 : p.effects().stream().filter(Objects::nonNull)
                .mapToLong(EffectV1::points).reduce(0, Math::addExact);
        if (points == 0) {
            log.debug("{} {} ({}) grants no characteristic points", envelope.eventType(), envelope.eventId(),
                    p.researchId());
            return;
        }
        PlayerId player;
        try {
            player = PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId"));
        } catch (UnprocessableEventException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new UnprocessableEventException("ResearchCompleted with a malformed playerId");
        }
        String researchId = required(p.researchId(), "ResearchCompleted.researchId");
        var outcome = grant.researchCompleted(new ResearchGrantFact(envelope.eventId(), player, researchId, points));
        log.info("{} {} ({}) for player {}: {} points, {}", envelope.eventType(), envelope.eventId(), researchId,
                player, points, outcome);
    }
}
