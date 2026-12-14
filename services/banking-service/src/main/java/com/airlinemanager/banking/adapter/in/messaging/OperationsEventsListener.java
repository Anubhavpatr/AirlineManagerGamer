package com.airlinemanager.banking.adapter.in.messaging;

import com.airlinemanager.banking.application.port.in.JudgeForecastsUseCase;
import com.airlinemanager.banking.application.port.in.RecordStructuralProfitUseCase;
import com.airlinemanager.banking.application.port.in.StructuralProfitFact;
import com.airlinemanager.banking.domain.model.PlayerId;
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

import static com.airlinemanager.banking.adapter.in.messaging.EnvelopeReader.required;

/**
 * Round 12 part 2 (brief M-b, ADR 0042): structural profits from {@code operations.result.events.v1}
 * ({@code DailyResultSettled} and {@code DailyResultUnpaid} v1). Two mini transactions, one thing each (R4):
 * <ol>
 *   <li>{@link RecordStructuralProfitUseCase}: inbox + {@code structural_profit_day} insert-if-absent;</li>
 *   <li>{@link JudgeForecastsUseCase}: the player's due forecast, judged once. It runs on every delivery, also a
 *       duplicate one, so a failure between the two is repaired by the retry (the error handler: 5 attempts, then
 *       the DLT).</li>
 * </ol>
 * {@code playerId} and {@code gameDay} are required (else the DLT); {@code structuralProfit} may be absent (an event
 * before round 9): nothing is recorded, the judging still runs. Every other field is ignored.
 */
@Component
class OperationsEventsListener {

    private static final Logger log = LoggerFactory.getLogger(OperationsEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.DAILY_RESULT_SETTLED,
            ConsumedTopics.DAILY_RESULT_UNPAID);

    /** Our reading of both events (the same three fields). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record DailyResultV1(String playerId, String gameDay, Long structuralProfit) {
    }

    private final RecordStructuralProfitUseCase record;
    private final JudgeForecastsUseCase judge;
    private final EnvelopeReader reader;

    OperationsEventsListener(RecordStructuralProfitUseCase record, JudgeForecastsUseCase judge, EnvelopeReader reader) {
        this.record = record;
        this.judge = judge;
        this.reader = reader;
    }

    @KafkaListener(id = "banking-operations-events", idIsGroup = false, topics = ConsumedTopics.OPERATIONS_RESULT_EVENTS)
    void onResultEvent(ConsumerRecord<String, String> consumerRecord) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(consumerRecord.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        StructuralProfitFact fact = fact(envelope, reader.payload(envelope, DailyResultV1.class));
        var recorded = record.record(fact);
        int judged = judge.judge(fact.playerId(), fact.gameDay());
        log.info("{} {} for player {} day {}: {}, {} forecast(s) judged", envelope.eventType(), envelope.eventId(),
                fact.playerId(), fact.gameDay(), recorded, judged);
    }

    static StructuralProfitFact fact(EventEnvelope envelope, DailyResultV1 p) {
        PlayerId player = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        LocalDate day;
        try {
            day = LocalDate.parse(required(p.gameDay(), envelope.eventType() + ".gameDay"));
        } catch (DateTimeParseException e) {
            throw new UnprocessableEventException(envelope.eventType() + " with a malformed gameDay");
        }
        return new StructuralProfitFact(envelope.eventId(), player, day, p.structuralProfit());
    }
}
