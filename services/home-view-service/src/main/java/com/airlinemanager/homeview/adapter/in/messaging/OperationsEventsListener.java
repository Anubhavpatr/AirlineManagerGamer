package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.DailyResultSettledFact;
import com.airlinemanager.homeview.application.port.in.DailyResultUnpaidFact;
import com.airlinemanager.homeview.application.port.in.ProjectOperationsUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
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
 * Projects {@code operations.result.events.v1} into the Home screen's daily result (ADR 0023):
 * DailyResultSettled and DailyResultUnpaid v1. Every other event on the topic is ignored. A missing
 * or malformed field is not retryable (DLT, via the shared error handler).
 */
@Component
class OperationsEventsListener {

    private static final Logger log = LoggerFactory.getLogger(OperationsEventsListener.class);
    private static final Set<String> HANDLED = Set.of(
            OperationsEvents.DAILY_RESULT_SETTLED, OperationsEvents.DAILY_RESULT_UNPAID);

    /** Our reading of {@code DailyResultSettled} v1 ({@code passengers} and {@code routes} are not shown on Home). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record DailyResultSettledV1(String playerId, String gameDay, Long revenue, Long costs, Long profit,
                                Long structuralProfit) {
    }

    /**
     * Our reading of {@code DailyResultUnpaid} v1 ({@code reason} is not shown on Home); the round 9 fields
     * {@code profit}, {@code revenue}, {@code costs}, {@code structuralProfit} are optional.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record DailyResultUnpaidV1(String playerId, String gameDay, Long amount, Long profit, Long revenue, Long costs,
                               Long structuralProfit) {
    }

    private final ProjectOperationsUseCase projectOperations;
    private final EnvelopeReader reader;

    OperationsEventsListener(ProjectOperationsUseCase projectOperations, EnvelopeReader reader) {
        this.projectOperations = projectOperations;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-operations-events", topics = OperationsEvents.RESULT_TOPIC)
    void onResultEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ProjectionOutcome outcome;
        String player;
        if (OperationsEvents.DAILY_RESULT_SETTLED.equals(envelope.eventType())) {
            DailyResultSettledV1 p = reader.payload(envelope, DailyResultSettledV1.class);
            require(p.revenue() != null && p.costs() != null && p.profit() != null,
                    "DailyResultSettled without revenue, costs or profit");
            player = p.playerId();
            outcome = projectOperations.dailyResultSettled(new DailyResultSettledFact(envelope.eventId(),
                    envelope.occurredAt(), PlayerId.of(p.playerId()), gameDay(p.gameDay()), p.revenue(), p.costs(),
                    p.profit(), p.structuralProfit()));
        } else {
            DailyResultUnpaidV1 p = reader.payload(envelope, DailyResultUnpaidV1.class);
            require(p.amount() != null && p.amount() >= 0, "DailyResultUnpaid without a non-negative amount");
            player = p.playerId();
            outcome = projectOperations.dailyResultUnpaid(new DailyResultUnpaidFact(envelope.eventId(),
                    envelope.occurredAt(), PlayerId.of(p.playerId()), gameDay(p.gameDay()), p.amount(), p.profit(),
                    p.revenue(), p.costs(), p.structuralProfit()));
        }
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), player, outcome);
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
