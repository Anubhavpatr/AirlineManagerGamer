package com.airlinemanager.progression.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.airlinemanager.progression.application.port.in.DailyResultFact;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact progression-service ← operations-service: {@code operations.DailyResultSettled} and
 * {@code operations.DailyResultUnpaid} v1, each with the round 9 additive fields ({@code structuralProfit},
 * {@code profit} on unpaid) and without them (a round 7/8 producer): the standing then records {@code profit}
 * (settled) or {@code −amount} (unpaid) as the day's structural profit.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "operations-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class OperationsEventsPactTest {

    static final String PLAYER = "eeeeeeee-ffff-0000-1111-222222222222";
    static final String ISO_DATE = "\\d{4}-\\d{2}-\\d{2}";

    final RecordingPort<RecordDailyResultUseCase> port = RecordingPort.of(RecordDailyResultUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.progression.adapter.in.messaging.ResultEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact result(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("DailyResult", PLAYER).topic("operations.result.events.v1")
                .payload(payload);
    }

    static PactDslJsonBody day() {
        return new PactDslJsonBody().uuid("playerId", PLAYER).stringMatcher("gameDay", ISO_DATE, "2026-12-13");
    }

    @Pact(consumer = "progression-service")
    V4Pact settledWithLoanCharges(MessagePactBuilder builder) {
        return result("operations.DailyResultSettled", day()
                .integerType("profit", 110_000L)
                .integerType("structuralProfit", 108_185L))
                .toPact(builder, "operations.DailyResultSettled v1: loan charges");
    }

    @Pact(consumer = "progression-service")
    V4Pact settled(MessagePactBuilder builder) {
        return result("operations.DailyResultSettled", day().integerType("profit", 110_000L))
                .toPact(builder, "operations.DailyResultSettled v1");
    }

    @Pact(consumer = "progression-service")
    V4Pact unpaidWithDayFigures(MessagePactBuilder builder) {
        return result("operations.DailyResultUnpaid", day()
                .integerType("amount", 4_200L)
                .integerType("profit", -3_000L)
                .integerType("structuralProfit", -4_815L))
                .toPact(builder, "operations.DailyResultUnpaid v1: day figures");
    }

    @Pact(consumer = "progression-service")
    V4Pact unpaid(MessagePactBuilder builder) {
        return result("operations.DailyResultUnpaid", day().integerType("amount", 75_000L))
                .toPact(builder, "operations.DailyResultUnpaid v1");
    }

    DailyResultFact deliver(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        DailyResultFact fact = port.only("dailyResult", DailyResultFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        return fact;
    }

    @Test
    @PactTestFor(pactMethod = "settledWithLoanCharges")
    void theStructuralProfitIsRecorded(V4Interaction.AsynchronousMessage message) {
        DailyResultFact fact = deliver(message);
        assertThat(fact.structuralProfit()).isEqualTo(108_185L);
        assertThat(fact.unpaidAmount()).isNull();
    }

    @Test
    @PactTestFor(pactMethod = "settled")
    void withoutStructuralProfitTheProfitIsUsed(V4Interaction.AsynchronousMessage message) {
        DailyResultFact fact = deliver(message);
        assertThat(fact.structuralProfit()).isNull();
        assertThat(fact.profit()).isEqualTo(110_000L);
    }

    @Test
    @PactTestFor(pactMethod = "unpaidWithDayFigures")
    void anUnpaidDayWithItsStructuralProfit(V4Interaction.AsynchronousMessage message) {
        DailyResultFact fact = deliver(message);
        assertThat(fact.structuralProfit()).isEqualTo(-4_815L);
        assertThat(fact.unpaidAmount()).isEqualTo(4_200L);
    }

    @Test
    @PactTestFor(pactMethod = "unpaid")
    void anUnpaidDayWithOnlyItsAmount(V4Interaction.AsynchronousMessage message) {
        DailyResultFact fact = deliver(message);
        assertThat(fact.structuralProfit()).isNull();
        assertThat(fact.profit()).isNull();
        assertThat(fact.unpaidAmount()).isEqualTo(75_000L);
    }
}
