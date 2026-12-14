package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.ProjectStandingUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RankRecordedFact;
import com.airlinemanager.homeview.application.port.in.StarsChangedFact;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;

/**
 * Projects {@code progression.standing.events.v1} into the Home standing block (ADR 0031): StarsChanged and
 * RankRecorded v1; {@code CharacteristicPointsAllocated} and unknown events are ignored. {@code previousStars} and
 * {@code previousPosition} may be {@code null} or absent (not read). A missing required field is not retryable.
 */
@Component
class ProgressionEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ProgressionEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ProgressionEvents.STARS_CHANGED, ProgressionEvents.RANK_RECORDED);

    /** Our reading of {@code progression.StarsChanged} v1 and {@code progression.RankRecorded} v1 (one shape). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record StandingV1(String playerId, String gameDay, Integer stars, String tier, Long sevenDayAverage,
                      Integer position, Integer players) {
    }

    private final ProjectStandingUseCase project;
    private final EnvelopeReader reader;

    ProgressionEventsListener(ProjectStandingUseCase project, EnvelopeReader reader) {
        this.project = project;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-progression-events", topics = ProgressionEvents.STANDING_TOPIC)
    void onStandingEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        StandingV1 p = reader.payload(envelope, StandingV1.class);
        require(p.stars() != null && p.tier() != null && p.sevenDayAverage() != null,
                envelope.eventType() + " without stars, tier or sevenDayAverage");
        PlayerId player = playerId(p.playerId());
        LocalDate day = gameDay(p.gameDay());
        ProjectionOutcome outcome;
        if (ProgressionEvents.STARS_CHANGED.equals(envelope.eventType())) {
            outcome = project.starsChanged(new StarsChangedFact(envelope.eventId(), envelope.occurredAt(), player, day,
                    p.stars(), p.tier(), p.sevenDayAverage()));
        } else {
            require(p.position() != null && p.players() != null && p.position() >= 1 && p.players() >= p.position(),
                    "RankRecorded without a position within players");
            outcome = project.rankRecorded(new RankRecordedFact(envelope.eventId(), envelope.occurredAt(), player, day,
                    p.position(), p.players(), p.sevenDayAverage(), p.stars(), p.tier()));
        }
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), player, outcome);
    }

    private static PlayerId playerId(String value) {
        try {
            return PlayerId.of(value);
        } catch (RuntimeException e) {
            throw new UnprocessableEventException("playerId must be a UUID, was " + value);
        }
    }

    private static LocalDate gameDay(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new UnprocessableEventException("gameDay must be an ISO date, was " + value);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new UnprocessableEventException(message);
        }
    }
}
