package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.DemandPenaltyFact;
import com.airlinemanager.operations.application.port.in.ReplicateDemandPenaltyUseCase;
import com.airlinemanager.operations.domain.model.DemandPenaltyChange;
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
 * {@code cargo.services.events.v1}: {@code cargo.CargoServicesChanged} v1 into the demand penalty replica (round 13
 * brief U-d, ADR 0045). {@code playerId} and {@code passengerDemandPenaltyBp} (0 to 400) are required;
 * {@code changedAt} may be absent, {@code null} or malformed (the envelope's {@code occurredAt} then); other fields
 * and event types are ignored. Errors go through the existing error handler (5 attempts, then the DLT; a bad
 * shape goes there at once).
 */
@Component
class CargoEventsListener {

    private static final Logger log = LoggerFactory.getLogger(CargoEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.CARGO_SERVICES_CHANGED);

    /** Our reading of {@code cargo.CargoServicesChanged} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CargoServicesChangedV1(String playerId, Integer passengerDemandPenaltyBp, String changedAt) {
    }

    private final ReplicateDemandPenaltyUseCase replicate;
    private final EnvelopeReader reader;

    CargoEventsListener(ReplicateDemandPenaltyUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-cargo-events", idIsGroup = false, topics = ConsumedTopics.CARGO_SERVICES_EVENTS)
    void onCargoEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        CargoServicesChangedV1 p = reader.payload(envelope, CargoServicesChangedV1.class);
        PlayerId player = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        int penalty = required(p.passengerDemandPenaltyBp(), envelope.eventType() + ".passengerDemandPenaltyBp");
        if (penalty < 0 || penalty > DemandPenaltyChange.MAX_PENALTY_BP) {
            throw new UnprocessableEventException(envelope.eventType() + ".passengerDemandPenaltyBp is not 0 to "
                    + DemandPenaltyChange.MAX_PENALTY_BP + ": " + penalty);
        }
        var outcome = replicate.cargoServicesChanged(new DemandPenaltyFact(envelope.eventId(), player, penalty,
                LoanEventsListener.changedAt(p.changedAt(), envelope.occurredAt())));
        log.info("{} {} of player {}: passenger demand penalty {} bp: {}", envelope.eventType(), envelope.eventId(),
                p.playerId(), penalty, outcome);
    }
}
