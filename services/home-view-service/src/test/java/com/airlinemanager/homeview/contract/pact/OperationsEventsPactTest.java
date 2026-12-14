package com.airlinemanager.homeview.contract.pact;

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
import com.airlinemanager.homeview.application.port.in.DailyResultSettledFact;
import com.airlinemanager.homeview.application.port.in.DailyResultUnpaidFact;
import com.airlinemanager.homeview.application.port.in.ProjectOperationsUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact home-view-service ← operations-service: {@code operations.DailyResultSettled} v1 (revenue, costs,
 * profit of a game day) and {@code operations.DailyResultUnpaid} v1 (the unpaid amount; Home shows revenue and costs
 * as {@code null} for such a day when the event carries neither, as a round 7/8 producer sends it). Round 9 (B6): the
 * additive {@code structuralProfit} for the seven-day strip, and the unpaid day's {@code profit}, {@code revenue} and
 * {@code costs}. The producer never sends these fields as {@code null}: they are absent or a number.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "operations-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class OperationsEventsPactTest {

    static final String PLAYER = "eeeeeeee-ffff-0000-1111-222222222222";
    static final String ISO_DATE = "\\d{4}-\\d{2}-\\d{2}";

    final RecordingPort<ProjectOperationsUseCase> port = RecordingPort.of(ProjectOperationsUseCase.class,
            ProjectionOutcome.APPLIED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.OperationsEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.homeview.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact result(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("DailyResult", PLAYER).topic("operations.result.events.v1")
                .payload(payload);
    }

    @Pact(consumer = "home-view-service")
    V4Pact settled(MessagePactBuilder builder) {
        return result("operations.DailyResultSettled", new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                .integerType("revenue", 420_000L)
                .integerType("costs", 310_000L)
                .integerType("profit", 110_000L))
                .toPact(builder, "operations.DailyResultSettled v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact unpaid(MessagePactBuilder builder) {
        return result("operations.DailyResultUnpaid", new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                .integerType("amount", 75_000L))
                .toPact(builder, "operations.DailyResultUnpaid v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact settledWithLoanCharges(MessagePactBuilder builder) {
        return result("operations.DailyResultSettled", new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                .integerType("revenue", 420_000L)
                .integerType("costs", 310_000L)
                .integerType("profit", 110_000L)
                .integerType("structuralProfit", 108_185L))
                .toPact(builder, "operations.DailyResultSettled v1: loan charges");
    }

    @Pact(consumer = "home-view-service")
    V4Pact unpaidWithDayFigures(MessagePactBuilder builder) {
        return result("operations.DailyResultUnpaid", new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                .integerType("amount", 4_200L)
                .integerType("profit", -3_000L)
                .integerType("revenue", 1_000L)
                .integerType("costs", 4_000L)
                .integerType("structuralProfit", -4_815L))
                .toPact(builder, "operations.DailyResultUnpaid v1: day figures");
    }

    @Test
    @PactTestFor(pactMethod = "settledWithLoanCharges")
    void aSettledDayFillsTheStripWithItsStructuralProfit(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        DailyResultSettledFact fact = port.only("dailyResultSettled", DailyResultSettledFact.class);
        assertThat(fact.profit()).isEqualTo(110_000L);
        assertThat(fact.structuralProfit()).isEqualTo(108_185L);
    }

    @Test
    @PactTestFor(pactMethod = "unpaidWithDayFigures")
    void anUnpaidDayShowsItsRevenueCostsAndProfit(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        DailyResultUnpaidFact fact = port.only("dailyResultUnpaid", DailyResultUnpaidFact.class);
        assertThat(fact.amount()).isEqualTo(4_200L);
        assertThat(fact.profit()).isEqualTo(-3_000L);
        assertThat(fact.revenue()).isEqualTo(1_000L);
        assertThat(fact.costs()).isEqualTo(4_000L);
        assertThat(fact.structuralProfit()).isEqualTo(-4_815L);
    }

    @Test
    @PactTestFor(pactMethod = "settled")
    void aSettledDayIsShown(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        DailyResultSettledFact fact = port.only("dailyResultSettled", DailyResultSettledFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(fact.revenue()).isEqualTo(420_000L);
        assertThat(fact.costs()).isEqualTo(310_000L);
        assertThat(fact.profit()).isEqualTo(110_000L);
    }

    @Test
    @PactTestFor(pactMethod = "unpaid")
    void anUnpaidDayIsShownWithItsAmount(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        DailyResultUnpaidFact fact = port.only("dailyResultUnpaid", DailyResultUnpaidFact.class);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(fact.amount()).isEqualTo(75_000L);
        assertThat(fact.profit()).isNull();
        assertThat(fact.revenue()).isNull();
        assertThat(fact.structuralProfit()).isNull();
    }
}
