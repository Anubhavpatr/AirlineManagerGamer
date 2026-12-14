package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.PayrollRateFact;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateTrainingPointsUseCase;
import com.airlinemanager.operations.application.port.in.TrainingPointsFact;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * {@code staff.workforce.events.v1}: {@code staff.WorkforceChanged} v1 into the payroll replica (round 10 brief,
 * B1) and, round 12 (brief T-f), {@code staff.TrainingPointsChanged} v1 into the training points replica.
 *
 * <p>{@code WorkforceChanged}: {@code playerId} and {@code dailyPayroll} are required. {@code TrainingPointsChanged}:
 * {@code playerId} and {@code points} with all six characteristics as integers {@code >= 0} are required (unknown
 * keys ignored). In both, {@code changedAt} may be absent, {@code null} or malformed (the envelope's
 * {@code occurredAt} then); other fields are ignored. Errors go through the existing error handler (5 attempts,
 * then the DLT).
 */
@Component
class StaffEventsListener {

    private static final Logger log = LoggerFactory.getLogger(StaffEventsListener.class);
    static final Set<String> HANDLED = Set.of(ConsumedTopics.WORKFORCE_CHANGED,
            ConsumedTopics.TRAINING_POINTS_CHANGED);

    /** Our reading of {@code WorkforceChanged}: only what operations needs. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WorkforceChangedV1(String playerId, Long dailyPayroll, String changedAt) {
    }

    /** Our reading of {@code TrainingPointsChanged} v1 (round 12, T-d). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TrainingPointsChangedV1(String playerId, Map<String, Integer> points, String changedAt) {
    }

    private final ReplicatePayrollRateUseCase replicate;
    private final ReplicateTrainingPointsUseCase replicateTraining;
    private final EnvelopeReader reader;

    StaffEventsListener(ReplicatePayrollRateUseCase replicate, ReplicateTrainingPointsUseCase replicateTraining,
                        EnvelopeReader reader) {
        this.replicate = replicate;
        this.replicateTraining = replicateTraining;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-staff-events", idIsGroup = false, topics = ConsumedTopics.WORKFORCE_EVENTS)
    void onWorkforceEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        if (ConsumedTopics.TRAINING_POINTS_CHANGED.equals(envelope.eventType())) {
            onTrainingPoints(envelope);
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

    private void onTrainingPoints(EventEnvelope envelope) throws JsonProcessingException {
        TrainingPointsChangedV1 p = reader.payload(envelope, TrainingPointsChangedV1.class);
        PlayerId player = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        Map<String, Integer> raw = required(p.points(), envelope.eventType() + ".points");
        Map<Characteristic, Integer> points = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            Integer v = required(raw.get(c.name()), envelope.eventType() + ".points." + c.name());
            if (v < 0) {
                throw new UnprocessableEventException(envelope.eventType() + ".points." + c.name() + " is negative");
            }
            points.put(c, v);
        }
        var outcome = replicateTraining.trainingPointsChanged(new TrainingPointsFact(envelope.eventId(), player,
                points, LoanEventsListener.changedAt(p.changedAt(), envelope.occurredAt())));
        log.info("{} {} of player {}: training points {}: {}", envelope.eventType(), envelope.eventId(),
                p.playerId(), points, outcome);
    }
}
