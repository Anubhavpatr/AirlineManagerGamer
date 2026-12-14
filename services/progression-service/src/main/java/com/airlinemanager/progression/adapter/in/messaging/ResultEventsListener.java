package com.airlinemanager.progression.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.progression.application.port.in.DailyResultFact;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase;
import com.airlinemanager.progression.domain.model.PlayerId;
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

import static com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader.required;

/**
 * Daily results from {@code operations.result.events.v1} into the standings (round 9 brief, A). Every round 9
 * field is optional: round 7 and 8 events have no {@code structuralProfit} (and the unpaid ones no
 * {@code profit}); {@code playerId} and {@code gameDay} are required.
 */
@Component
class ResultEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResultEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.DAILY_RESULT_SETTLED,
            ConsumedTopics.DAILY_RESULT_UNPAID);

    /** Our reading of {@code operations.DailyResultSettled} v1 and {@code DailyResultUnpaid} v1 (one shape). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record DailyResultV1(String playerId, String gameDay, Long profit, Long amount, Long structuralProfit) {
    }

    private final RecordDailyResultUseCase record;
    private final EnvelopeReader reader;

    ResultEventsListener(RecordDailyResultUseCase record, EnvelopeReader reader) {
        this.record = record;
        this.reader = reader;
    }

    @KafkaListener(id = "progression-result-events", idIsGroup = false, topics = ConsumedTopics.RESULT_EVENTS)
    void onResultEvent(ConsumerRecord<String, String> consumerRecord) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(consumerRecord.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        DailyResultV1 p = reader.payload(envelope, DailyResultV1.class);
        var outcome = record.dailyResult(fact(envelope, p));
        log.info("{} {} for player {} day {}: {}", envelope.eventType(), envelope.eventId(), p.playerId(),
                p.gameDay(), outcome);
    }

    static DailyResultFact fact(EventEnvelope envelope, DailyResultV1 p) {
        boolean unpaid = ConsumedTopics.DAILY_RESULT_UNPAID.equals(envelope.eventType());
        Long unpaidAmount = unpaid ? p.amount() : null;
        if (p.structuralProfit() == null && p.profit() == null && unpaidAmount == null) {
            throw new UnprocessableEventException(envelope.eventType() + " without structuralProfit, profit or amount");
        }
        LocalDate day;
        try {
            day = LocalDate.parse(required(p.gameDay(), envelope.eventType() + ".gameDay"));
        } catch (DateTimeParseException e) {
            throw new UnprocessableEventException(envelope.eventType() + " with a malformed gameDay");
        }
        PlayerId player;
        try {
            player = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        } catch (RuntimeException e) {
            if (e instanceof UnprocessableEventException u) {
                throw u;
            }
            throw new UnprocessableEventException(envelope.eventType() + " with a malformed playerId");
        }
        return new DailyResultFact(envelope.eventId(), envelope.occurredAt(), player, day, p.structuralProfit(),
                p.profit(), unpaidAmount);
    }
}
