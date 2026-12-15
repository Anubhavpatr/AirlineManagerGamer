package com.airlinemanager.cargo.adapter.in.messaging;

import com.airlinemanager.cargo.application.port.in.CargoUnlocksFact;
import com.airlinemanager.cargo.application.port.in.ReplicateUnlocksUseCase;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.ServiceSide;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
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
import java.util.Set;

import static com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader.required;

/**
 * Cargo unlocks from {@code research.research.events.v1}: ResearchCompleted v1 effects {@code CARGO_UNLOCKED} (the
 * player may use cargo) and {@code CARGO_SERVICE_UNLOCK} ({@code ref} {@code <SERVICE_ID>:PREMIUM} or
 * {@code <SERVICE_ID>:BUDGET}; an unknown service or side is ignored and logged). Other events, effect kinds and
 * {@code track} values are ignored, and an event with nothing for cargo writes nothing. A missing or malformed
 * {@code completedAt} falls back to the envelope's {@code occurredAt}.
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /** Our reading of {@code research.ResearchCompleted} v1: only what cargo needs, everything nullable. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, String completedAt, List<EffectV1> effects) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record EffectV1(String kind, String ref) {
    }

    private final ReplicateUnlocksUseCase replicate;
    private final EnvelopeReader reader;

    ResearchEventsListener(ReplicateUnlocksUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "cargo-research-events", idIsGroup = false, topics = ConsumedTopics.RESEARCH_EVENTS)
    void onResearchEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ResearchCompletedV1 p = reader.payload(envelope, ResearchCompletedV1.class);
        List<EffectV1> effects = p.effects() == null ? List.of() : p.effects().stream().filter(Objects::nonNull)
                .filter(e -> ConsumedTopics.CARGO_UNLOCKED.equals(e.kind())
                        || ConsumedTopics.CARGO_SERVICE_UNLOCK.equals(e.kind())).toList();
        if (effects.isEmpty()) {
            return;
        }
        PlayerId player = PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId"));
        String researchId = p.researchId() == null || p.researchId().isBlank() ? "unknown" : p.researchId();
        Instant completedAt = completedAt(p.completedAt(), envelope.occurredAt());
        List<CargoUnlock> unlocks = new ArrayList<>();
        for (EffectV1 effect : effects) {
            CargoUnlock unlock = unlock(effect, player, researchId, completedAt);
            if (unlock == null) {
                log.warn("{} {} ({}): ignoring {} with unknown ref {}", envelope.eventType(), envelope.eventId(),
                        researchId, effect.kind(), effect.ref());
            } else {
                unlocks.add(unlock);
            }
        }
        if (unlocks.isEmpty()) {
            return;
        }
        var outcome = replicate.researchCompleted(new CargoUnlocksFact(envelope.eventId(), envelope.occurredAt(),
                player, unlocks));
        log.info("{} {} ({}) for player {}: cargo unlocks {}: {}", envelope.eventType(), envelope.eventId(),
                researchId, player, unlocks.stream().map(CargoUnlock::ref).toList(), outcome);
    }

    private static CargoUnlock unlock(EffectV1 effect, PlayerId player, String researchId, Instant completedAt) {
        if (ConsumedTopics.CARGO_UNLOCKED.equals(effect.kind())) {
            return CargoUnlock.cargo(player, researchId, completedAt);
        }
        String[] parts = effect.ref() == null ? new String[0] : effect.ref().split(":", -1);
        if (parts.length != 2) {
            return null;
        }
        CargoServiceId service = CargoServiceId.parseOrNull(parts[0]);
        ServiceSide side = ServiceSide.parseOrNull(parts[1]);
        return service == null || side == null ? null
                : CargoUnlock.service(player, service, side, researchId, completedAt);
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
