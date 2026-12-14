package com.airlinemanager.operations.contract.pact;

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
import com.airlinemanager.operations.application.port.in.PayrollRateFact;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateTrainingPointsUseCase;
import com.airlinemanager.operations.application.port.in.TrainingPointsFact;
import com.airlinemanager.operations.domain.model.Characteristic;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← staff-service (round 10 brief, B1 and B4): {@code staff.WorkforceChanged} v1
 * sets the replicated daily payroll; operations reads {@code playerId}, {@code dailyPayroll} and {@code changedAt}.
 * Round 12 (brief T-h): {@code staff.TrainingPointsChanged} v1 sets the replicated training points; operations reads
 * {@code playerId}, the six {@code points} and {@code changedAt}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "staff-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class StaffEventsPactTest {

    static final String PLAYER = "55555555-6666-7777-8888-999999999999";

    final RecordingPort<ReplicatePayrollRateUseCase> port = RecordingPort.of(ReplicatePayrollRateUseCase.class,
            null);
    final RecordingPort<ReplicateTrainingPointsUseCase> trainingPort = RecordingPort.of(
            ReplicateTrainingPointsUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.StaffEventsListener", port.port(), trainingPort.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "operations-service")
    V4Pact workforceChanged(MessagePactBuilder builder) {
        return EnvelopePact.event("staff.WorkforceChanged", 1).aggregate("Workforce", PLAYER)
                .topic("staff.workforce.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .integerType("dailyPayroll", 3_840L)
                        .stringMatcher("changedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z"))
                .toPact(builder, "staff.WorkforceChanged v1");
    }

    @Test
    @PactTestFor(pactMethod = "workforceChanged")
    void theDailyPayrollIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        PayrollRateFact fact = port.only("workforceChanged", PayrollRateFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value()).isEqualTo(UUID.fromString(PLAYER));
        assertThat(fact.dailyPayroll()).isEqualTo(3_840L);
        assertThat(fact.changedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
    }

    // --- round 12 part 1 (T-h): the staff training points ---------------------------------------------

    @Pact(consumer = "operations-service")
    V4Pact trainingPointsChanged(MessagePactBuilder builder) {
        return EnvelopePact.event("staff.TrainingPointsChanged", 1).aggregate("Workforce", PLAYER)
                .topic("staff.workforce.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .object("points")
                        .integerType("VALUE_FOR_MONEY", 10L)
                        .integerType("COMFORT", 0L)
                        .integerType("RELIABILITY", 20L)
                        .integerType("ONBOARD_EXPERIENCE", 0L)
                        .integerType("EXTRAS", 0L)
                        .integerType("SAFETY", 30L)
                        .closeObject()
                        .asBody()
                        .stringMatcher("changedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z"))
                .toPact(builder, "staff.TrainingPointsChanged v1");
    }

    @Test
    @PactTestFor(pactMethod = "trainingPointsChanged")
    void theTrainingPointsAreReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        port.assertNoCall();
        TrainingPointsFact fact = trainingPort.only("trainingPointsChanged", TrainingPointsFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value()).isEqualTo(UUID.fromString(PLAYER));
        assertThat(fact.points()).hasSize(6).containsEntry(Characteristic.VALUE_FOR_MONEY, 10)
                .containsEntry(Characteristic.RELIABILITY, 20).containsEntry(Characteristic.SAFETY, 30)
                .containsEntry(Characteristic.COMFORT, 0);
        assertThat(fact.changedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
    }
}
