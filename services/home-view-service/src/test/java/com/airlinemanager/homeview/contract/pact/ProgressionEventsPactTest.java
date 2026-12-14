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
import com.airlinemanager.homeview.application.port.in.ProjectStandingUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RankRecordedFact;
import com.airlinemanager.homeview.application.port.in.StarsChangedFact;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact home-view-service ← progression-service (round 9 B6): {@code progression.StarsChanged} and
 * {@code progression.RankRecorded} v1 fill the Home standing block. Only the fields Home reads: the producer's
 * {@code previousStars} and {@code previousPosition} (and their null variants) were removed in round 10 (P10-c).
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "progression-service", providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
class ProgressionEventsPactTest {

    static final String PLAYER = "55555555-6666-7777-8888-999999999999";
    static final String ISO_DATE = "\\d{4}-\\d{2}-\\d{2}";
    static final String TIERS = "NONE|REGIONAL|CONTINENTAL|GLOBAL";

    final RecordingPort<ProjectStandingUseCase> port = RecordingPort.of(ProjectStandingUseCase.class,
            ProjectionOutcome.APPLIED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.ProgressionEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.homeview.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact standing(String eventType, String aggregateType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate(aggregateType, PLAYER)
                .topic("progression.standing.events.v1").payload(payload);
    }

    static PactDslJsonBody stars(int stars, long average) {
        return new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                .integerType("stars", stars)
                .stringMatcher("tier", TIERS, "REGIONAL")
                .integerType("sevenDayAverage", average);
    }

    static PactDslJsonBody rank(int position, long average, int stars) {
        return new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringMatcher("gameDay", ISO_DATE, "2026-12-13")
                .integerType("position", position)
                .integerType("players", 12)
                .integerType("sevenDayAverage", average)
                .integerType("stars", stars)
                .stringMatcher("tier", TIERS, "REGIONAL");
    }

    @Pact(consumer = "home-view-service")
    V4Pact starsChanged(MessagePactBuilder builder) {
        return standing("progression.StarsChanged", "Standing", stars(2, 20_000))
                .toPact(builder, "progression.StarsChanged v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact rankRecorded(MessagePactBuilder builder) {
        return standing("progression.RankRecorded", "Ranking", rank(2, 20_000, 2))
                .toPact(builder, "progression.RankRecorded v1");
    }

    StarsChangedFact starsFact(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        StarsChangedFact fact = port.only("starsChanged", StarsChangedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(fact.tier()).isEqualTo("REGIONAL");
        return fact;
    }

    RankRecordedFact rankFact(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        RankRecordedFact fact = port.only("rankRecorded", RankRecordedFact.class);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.gameDay()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(fact.players()).isEqualTo(12);
        return fact;
    }

    @Test
    @PactTestFor(pactMethod = "starsChanged")
    void aStarChangeIsShown(V4Interaction.AsynchronousMessage message) {
        StarsChangedFact fact = starsFact(message);
        assertThat(fact.stars()).isEqualTo(2);
        assertThat(fact.sevenDayAverage()).isEqualTo(20_000L);
    }

    @Test
    @PactTestFor(pactMethod = "rankRecorded")
    void aRankIsShown(V4Interaction.AsynchronousMessage message) {
        RankRecordedFact fact = rankFact(message);
        assertThat(fact.position()).isEqualTo(2);
        assertThat(fact.stars()).isEqualTo(2);
    }
}
