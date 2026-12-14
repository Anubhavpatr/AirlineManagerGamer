package com.airlinemanager.banking.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.banking.application.port.in.JudgeForecastsUseCase;
import com.airlinemanager.banking.application.port.in.RecordStructuralProfitUseCase;
import com.airlinemanager.banking.application.port.in.StructuralProfitFact;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact banking-service ← operations-service (round 12 part 2, brief M-e, ADR 0042):
 * {@code operations.DailyResultSettled} and {@code operations.DailyResultUnpaid} v1. Banking reads only
 * {@code playerId}, {@code gameDay} and {@code structuralProfit} (the structural profit that judges a market loan's
 * forecast); the result is recorded, then the judging runs for that day.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "operations-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class OperationsEventsPactTest {

    static final String PLAYER = "eeeeeeee-ffff-0000-1111-222222222222";
    static final String ISO_DATE = "\\d{4}-\\d{2}-\\d{2}";

    final RecordingPort<RecordStructuralProfitUseCase> record = RecordingPort.of(RecordStructuralProfitUseCase.class,
            RecordStructuralProfitUseCase.Outcome.RECORDED);
    final RecordingPort<JudgeForecastsUseCase> judge = RecordingPort.of(JudgeForecastsUseCase.class, 0);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.banking.adapter.in.messaging.OperationsEventsListener", record.port(), judge.port(),
            PackagePrivate.construct("com.airlinemanager.banking.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact result(String eventType, long structuralProfit) {
        return EnvelopePact.event(eventType, 1).aggregate("DailyResult", PLAYER).topic("operations.result.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                        .integerType("structuralProfit", structuralProfit));
    }

    @Pact(consumer = "banking-service")
    V4Pact settled(MessagePactBuilder builder) {
        return result("operations.DailyResultSettled", 108_185L)
                .toPact(builder, "operations.DailyResultSettled v1: structural profit");
    }

    @Pact(consumer = "banking-service")
    V4Pact unpaid(MessagePactBuilder builder) {
        return result("operations.DailyResultUnpaid", -4_815L)
                .toPact(builder, "operations.DailyResultUnpaid v1: structural profit");
    }

    @Test
    @PactTestFor(pactMethod = "settled")
    void aSettledDayIsRecordedThenJudged(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        StructuralProfitFact fact = record.only("record", StructuralProfitFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(fact.structuralProfit()).isEqualTo(108_185L);
        assertThat(judge.calls()).singleElement().satisfies(call -> assertThat(call.method()).isEqualTo("judge"));
    }

    @Test
    @PactTestFor(pactMethod = "unpaid")
    void anUnpaidDayIsRecordedThenJudged(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        StructuralProfitFact fact = record.only("record", StructuralProfitFact.class);
        assertThat(fact.structuralProfit()).isEqualTo(-4_815L);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(judge.calls()).hasSize(1);
    }
}
