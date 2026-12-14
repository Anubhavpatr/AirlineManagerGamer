package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.PayrollRateFact;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * The payroll replica from {@code staff.workforce.events.v1} (round 10 brief, B1): {@code staff.WorkforceChanged}
 * v1. {@code playerId} and {@code dailyPayroll} are required; {@code changedAt} may be absent, {@code null} or
 * malformed (the envelope's {@code occurredAt} then); the other fields and unknown ones are ignored. Errors go
 * through the existing error handler (5 attempts, then the DLT).
 */
@Component
class StaffEventsListener {

    private static final Logger log = LoggerFactory.getLogger(StaffEventsListener.class);
    static final Set<String> HANDLED = Set.of(ConsumedTopics.WORKFORCE_CHANGED);

    /** Our reading of {@code WorkforceChanged}: only what operations needs. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WorkforceChangedV1(String playerId, Long dailyPayroll, String changedAt) {
    }

    private final ReplicatePayrollRateUseCase replicate;
    private final EnvelopeReader reader;

    StaffEventsListener(ReplicatePayrollRateUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-staff-events", idIsGroup = false, topics = ConsumedTopics.WORKFORCE_EVENTS)
    void onWorkforceEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        WorkforceChangedV1 p = reader.payload(envelope, WorkforceChangedV1.class);
        long payroll = required(p.dailyPayroll(), envelope.eventType() + ".dailyPayroll");
        if (payroll < 0) {
            throw new UnprocessableEventException(envelope.eventType() + ".dailyPayroll is negative");
        }
        PlayerId player = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        var outcome = replicate.workforceChanged(new PayrollRateFact(envelope.eventId(), player, payroll,
                LoanEventsListener.changedAt(p.changedAt(), envelope.occurredAt())));
        log.info("{} {} of player {}: daily payroll {}: {}", envelope.eventType(), envelope.eventId(), p.playerId(),
                payroll, outcome);
    }
}
