package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.DemandPenaltyFact;
import com.airlinemanager.operations.application.port.in.ReplicateDemandPenaltyUseCase;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 13 (U-d): {@code cargo.services.events.v1} as operations reads it. */
class CargoEventsListenerTest {

    final List<DemandPenaltyFact> calls = new ArrayList<>();
    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();

    final CargoEventsListener listener = new CargoEventsListener(f -> {
        calls.add(f);
        return ReplicateDemandPenaltyUseCase.Outcome.INSERTED;
    }, new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    void receive(String type, String payload) throws Exception {
        listener.onCargoEvent(new ConsumerRecord<>(ConsumedTopics.CARGO_SERVICES_EVENTS, 0, 0L, player, """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"CargoServices","aggregateId":"%s",
                 "occurredAt":"2026-12-14T04:14:51Z","producer":"cargo-service","payload":%s}
                """.formatted(eventId, type, player, payload)));
    }

    @Test
    void cargoServicesChangedCarriesThePenalty() throws Exception {
        receive("cargo.CargoServicesChanged", """
                {"playerId":"%s","passengerDemandPenaltyBp":250,"changedAt":"2026-12-14T04:14:50Z","future":1}"""
                .formatted(player));
        assertThat(calls).containsExactly(new DemandPenaltyFact(eventId, PlayerId.of(player), 250,
                Instant.parse("2026-12-14T04:14:50Z")));
    }

    @Test
    void anAbsentNullOrMalformedChangedAtIsTheEnvelopesTime() throws Exception {
        for (String changedAt : new String[]{"", ",\"changedAt\":null", ",\"changedAt\":\"yesterday\""}) {
            receive("cargo.CargoServicesChanged",
                    "{\"playerId\":\"%s\",\"passengerDemandPenaltyBp\":0%s}".formatted(player, changedAt));
        }
        assertThat(calls).hasSize(3).extracting(DemandPenaltyFact::changedAt)
                .containsOnly(Instant.parse("2026-12-14T04:14:51Z"));
    }

    @Test
    void aMissingOrOutOfRangePenaltyOrAMissingPlayerIsUnprocessable() {
        for (String payload : new String[]{"{\"playerId\":\"" + player + "\"}",
                "{\"playerId\":\"" + player + "\",\"passengerDemandPenaltyBp\":-1}",
                "{\"playerId\":\"" + player + "\",\"passengerDemandPenaltyBp\":401}",
                "{\"passengerDemandPenaltyBp\":100}"}) {
            assertThatThrownBy(() -> receive("cargo.CargoServicesChanged", payload))
                    .isInstanceOf(UnprocessableEventException.class);
        }
        assertThat(calls).isEmpty();
    }

    @Test
    void otherEventTypesAreIgnored() throws Exception {
        receive("cargo.SomethingElse", "{}");
        assertThat(calls).isEmpty();
    }
}
