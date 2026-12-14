package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.LoanEventFact;
import com.airlinemanager.operations.application.port.in.ReplicateLoanChargesUseCase;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PlayerId;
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
import java.util.Set;
import java.util.UUID;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * The loan charge replica from {@code banking.loan.events.v1} (round 9 brief, B1): {@code LoanDisbursed},
 * {@code LoanTermsChanged}, {@code LoanRepaid}, {@code LoanDefaulted} v1. Installment events and others are
 * ignored. {@code weeklyPayment} is required on {@code LoanDisbursed} and {@code LoanTermsChanged};
 * {@code changedAt} may be absent or {@code null} (the envelope's {@code occurredAt} then); unknown fields are
 * ignored. Errors go through the existing error handler (5 attempts, then the DLT).
 */
@Component
class LoanEventsListener {

    private static final Logger log = LoggerFactory.getLogger(LoanEventsListener.class);
    static final Set<String> HANDLED = Set.of(ConsumedTopics.LOAN_DISBURSED, ConsumedTopics.LOAN_TERMS_CHANGED,
            ConsumedTopics.LOAN_REPAID, ConsumedTopics.LOAN_DEFAULTED);

    /** Our reading of the four loan events: only what operations needs. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record LoanEventV1(String loanId, String playerId, Long weeklyPayment, String changedAt) {
    }

    private final ReplicateLoanChargesUseCase replicate;
    private final EnvelopeReader reader;

    LoanEventsListener(ReplicateLoanChargesUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-loan-events", idIsGroup = false, topics = ConsumedTopics.LOAN_EVENTS)
    void onLoanEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        LoanEventV1 p = reader.payload(envelope, LoanEventV1.class);
        LoanCharge.LoanEvent event = switch (envelope.eventType()) {
            case ConsumedTopics.LOAN_DISBURSED -> LoanCharge.LoanEvent.DISBURSED;
            case ConsumedTopics.LOAN_TERMS_CHANGED -> LoanCharge.LoanEvent.TERMS_CHANGED;
            case ConsumedTopics.LOAN_REPAID -> LoanCharge.LoanEvent.REPAID;
            default -> LoanCharge.LoanEvent.DEFAULTED;
        };
        Long weekly = null;
        Instant at = envelope.occurredAt();
        if (event == LoanCharge.LoanEvent.DISBURSED || event == LoanCharge.LoanEvent.TERMS_CHANGED) {
            weekly = required(p.weeklyPayment(), envelope.eventType() + ".weeklyPayment");
            if (weekly < 0) {
                throw new UnprocessableEventException(envelope.eventType() + ".weeklyPayment is negative");
            }
        }
        if (event == LoanCharge.LoanEvent.TERMS_CHANGED) {
            at = changedAt(p.changedAt(), envelope.occurredAt());
        }
        var outcome = replicate.loanEvent(new LoanEventFact(envelope.eventId(), event,
                uuid(required(p.loanId(), envelope.eventType() + ".loanId")),
                PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId")), weekly, at));
        log.info("{} {} for loan {} of player {}: {}", envelope.eventType(), envelope.eventId(), p.loanId(),
                p.playerId(), outcome);
    }

    static Instant changedAt(String value, Instant fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new UnprocessableEventException("Malformed loanId " + value);
        }
    }
}
