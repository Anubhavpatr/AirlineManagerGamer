package com.airlinemanager.staff.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.staff.application.port.in.ApplyResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.RecordResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.ResearchPerksFact;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader.required;

/**
 * Staff perks from {@code research.research.events.v1} (round 13 brief U-e, ADR 0045): the
 * {@code HIRING_DISCOUNT_PERCENT}, {@code TRAINING_DISCOUNT_PERCENT} and {@code MANAGER_COVER_BONUS} effects of
 * {@code ResearchCompleted} v1, whose {@code value} is the player's new total. Other events, kinds and tracks are
 * ignored; {@code effects}, entries, {@code value} and {@code completedAt} may be absent or {@code null}.
 *
 * <p>Two mini transactions: store the totals (inbox), then recompute the workforce. The second is idempotent and runs
 * for a duplicate event too, so a redelivery after a crash between them completes it.
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /** Our reading of {@code research.ResearchCompleted} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, String completedAt, List<EffectV1> effects) {
    }

    /** One effect; {@code value} is read leniently (a whole number, or nothing). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EffectV1(String kind, JsonNode value) {

        long total() {
            return value != null && value.isIntegralNumber() && value.canConvertToLong() ? value.asLong() : 0;
        }
    }

    private final RecordResearchPerksUseCase record;
    private final ApplyResearchPerksUseCase apply;
    private final EnvelopeReader reader;

    ResearchEventsListener(RecordResearchPerksUseCase record, ApplyResearchPerksUseCase apply, EnvelopeReader reader) {
        this.record = record;
        this.apply = apply;
        this.reader = reader;
    }

    @KafkaListener(id = "staff-research-events", idIsGroup = false, topics = ConsumedTopics.RESEARCH_EVENTS)
    void onResearchEvent(ConsumerRecord<String, String> consumerRecord) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(consumerRecord.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ResearchCompletedV1 p = reader.payload(envelope, ResearchCompletedV1.class);
        ResearchPerks perks = ResearchPerks.clamped(largest(p, ConsumedTopics.HIRING_DISCOUNT_PERCENT),
                largest(p, ConsumedTopics.TRAINING_DISCOUNT_PERCENT), largest(p, ConsumedTopics.MANAGER_COVER_BONUS));
        if (perks.isNone()) {
            log.debug("{} {} ({}) has no staff perk", envelope.eventType(), envelope.eventId(), p.researchId());
            return;
        }
        PlayerId player = PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId"));
        var recorded = record.researchCompleted(new ResearchPerksFact(envelope.eventId(), player, perks,
                completedAt(p.completedAt(), envelope.occurredAt())));
        var applied = apply.recompute(player);
        log.info("{} {} ({}) for player {}: {}: {}, workforce {}", envelope.eventType(), envelope.eventId(),
                p.researchId(), player, perks, recorded, applied);
    }

    private static long largest(ResearchCompletedV1 p, String kind) {
        return p.effects() == null ? 0 : p.effects().stream().filter(Objects::nonNull)
                .filter(e -> kind.equals(e.kind())).mapToLong(EffectV1::total).max().orElse(0);
    }

    private static Instant completedAt(String value, Instant fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }
}
