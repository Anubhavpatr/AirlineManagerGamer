package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.ApplyStudyDiscountsUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateServiceUnlocksUseCase;
import com.airlinemanager.operations.application.port.in.ServiceUnlockFact;
import com.airlinemanager.operations.application.port.in.StudyDiscountFact;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;
import com.airlinemanager.operations.domain.model.ServiceUnlock;
import com.airlinemanager.outbox.EventEnvelope;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * Study discounts and service unlocks from {@code research.research.events.v1}: {@code ResearchCompleted} v1
 * {@code AUDIT_DISCOUNT_PERCENT} and {@code SIMULATION_DISCOUNT_PERCENT} effects, whose {@code value} is the
 * player's new total (round 8, ADR 0028), and {@code SERVICE_UNLOCK} effects, whose {@code ref} is
 * {@code <SERVICE_ID>:PREMIUM|BUDGET} (round 11, ADR 0038; an unknown service id or side is ignored and logged).
 * Other events, effect kinds and {@code track} values are ignored; {@code effects}, entries, {@code ref},
 * {@code value} and {@code completedAt} may be absent or {@code null} (a missing {@code completedAt} falls back
 * to the envelope's {@code occurredAt}). An event with nothing to apply writes nothing. Discounts and unlocks are
 * two use cases, each one transaction with its own inbox key. Errors go through the existing error handler
 * (5 attempts, then the DLT).
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /** Our reading of {@code research.ResearchCompleted} v1: only what operations needs, everything nullable. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, String completedAt, List<EffectV1> effects) {
    }

    /** One effect; {@code value} is read leniently (a whole number, or nothing). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EffectV1(String kind, String ref, JsonNode value) {

        OptionalLong longValue() {
            return value != null && value.canConvertToLong() && value.isIntegralNumber()
                    ? OptionalLong.of(value.asLong()) : OptionalLong.empty();
        }
    }

    private final ApplyStudyDiscountsUseCase applyDiscounts;
    private final ReplicateServiceUnlocksUseCase replicateUnlocks;
    private final EnvelopeReader reader;

    ResearchEventsListener(ApplyStudyDiscountsUseCase applyDiscounts, ReplicateServiceUnlocksUseCase replicateUnlocks,
                           EnvelopeReader reader) {
        this.applyDiscounts = applyDiscounts;
        this.replicateUnlocks = replicateUnlocks;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-research-events", idIsGroup = false, topics = ConsumedTopics.RESEARCH_EVENTS)
    void onResearchEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ResearchCompletedV1 p = reader.payload(envelope, ResearchCompletedV1.class);
        replicateServiceUnlocks(envelope, p);
        Long audit = largest(p, ConsumedTopics.AUDIT_DISCOUNT_PERCENT);
        Long simulation = largest(p, ConsumedTopics.SIMULATION_DISCOUNT_PERCENT);
        if (audit == null && simulation == null) {
            log.debug("{} {} ({}) changes no study discount", envelope.eventType(), envelope.eventId(), p.researchId());
            return;
        }
        var outcome = applyDiscounts.researchCompleted(new StudyDiscountFact(envelope.eventId(),
                PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId")),
                completedAt(p.completedAt(), envelope.occurredAt()), audit, simulation));
        log.info("{} {} ({}) for player {}: audit {} %, simulation {} %: {}", envelope.eventType(), envelope.eventId(),
                p.researchId(), p.playerId(), audit, simulation, outcome);
    }

    private void replicateServiceUnlocks(EventEnvelope envelope, ResearchCompletedV1 p) {
        if (p.effects() == null) {
            return;
        }
        List<EffectV1> effects = p.effects().stream().filter(Objects::nonNull)
                .filter(e -> ConsumedTopics.SERVICE_UNLOCK.equals(e.kind())).toList();
        if (effects.isEmpty()) {
            return;
        }
        PlayerId player = PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId"));
        Instant completedAt = completedAt(p.completedAt(), envelope.occurredAt());
        String researchId = p.researchId() == null ? "unknown" : p.researchId();
        List<ServiceUnlock> unlocks = new ArrayList<>();
        for (EffectV1 effect : effects) {
            ServiceUnlock unlock = serviceUnlock(player, effect.ref(), researchId, completedAt);
            if (unlock == null) {
                log.warn("{} {} ({}): ignoring SERVICE_UNLOCK with unknown ref {}", envelope.eventType(),
                        envelope.eventId(), researchId, effect.ref());
            } else {
                unlocks.add(unlock);
            }
        }
        if (unlocks.isEmpty()) {
            return;
        }
        var outcome = replicateUnlocks.researchCompleted(new ServiceUnlockFact(envelope.eventId(), player, unlocks));
        log.info("{} {} ({}) for player {}: service unlocks {}: {}", envelope.eventType(), envelope.eventId(), researchId,
                player, unlocks.stream().map(u -> u.serviceId() + ":" + u.side()).toList(), outcome);
    }

    /** {@code <SERVICE_ID>:PREMIUM|BUDGET} of a known service, else {@code null}. */
    static ServiceUnlock serviceUnlock(PlayerId player, String ref, String researchId, Instant completedAt) {
        if (ref == null) {
            return null;
        }
        int colon = ref.indexOf(':');
        if (colon < 0) {
            return null;
        }
        ServiceId service = ServiceId.parseOrNull(ref.substring(0, colon));
        ServiceSide side = ServiceSide.parseOrNull(ref.substring(colon + 1));
        return service == null || side == null ? null : new ServiceUnlock(player, service, side, researchId, completedAt);
    }

    /** The largest total of {@code kind} in the event, or null when it has none with a value. */
    static Long largest(ResearchCompletedV1 p, String kind) {
        if (p.effects() == null) {
            return null;
        }
        return p.effects().stream()
                .filter(Objects::nonNull)
                .filter(e -> kind.equals(e.kind()))
                .map(EffectV1::longValue)
                .filter(OptionalLong::isPresent)
                .map(OptionalLong::getAsLong)
                .max(Long::compare)
                .orElse(null);
    }

    static Instant completedAt(String value, Instant fallback) {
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
