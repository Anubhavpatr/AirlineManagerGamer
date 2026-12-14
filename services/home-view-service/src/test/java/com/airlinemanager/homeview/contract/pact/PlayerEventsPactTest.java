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
import com.airlinemanager.homeview.application.port.in.PlayerCreatedFact;
import com.airlinemanager.homeview.application.port.in.PlayerProfileUpdatedFact;
import com.airlinemanager.homeview.application.port.in.ProjectPlayerUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact home-view-service ← player-service: {@code player.PlayerCreated} v1 and
 * {@code player.PlayerProfileUpdated} v1 feed the Home player block; {@code avatarUrl} may be {@code null}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "player-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class PlayerEventsPactTest {

    static final String PLAYER = "22222222-3333-4444-5555-666666666666";
    static final String AVATAR = "https://cdn.example.test/avatars/skyline.png";

    final RecordingPort<ProjectPlayerUseCase> port = RecordingPort.of(ProjectPlayerUseCase.class,
            ProjectionOutcome.APPLIED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.PlayerEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.homeview.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact player(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Player", PLAYER).topic("player.player.events.v1")
                .payload(payload);
    }

    static PactDslJsonBody created(boolean avatar) {
        PactDslJsonBody body = new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringType("displayName", "skyline_ops")
                .integerType("rank", 1);
        return avatar ? body.stringType("avatarUrl", AVATAR) : body.nullValue("avatarUrl");
    }

    static PactDslJsonBody updated(boolean avatar) {
        PactDslJsonBody body = new PactDslJsonBody()
                .uuid("playerId", PLAYER)
                .stringType("displayName", "Skyline Ops");
        return avatar ? body.stringType("avatarUrl", AVATAR) : body.nullValue("avatarUrl");
    }

    @Pact(consumer = "home-view-service")
    V4Pact playerCreated(MessagePactBuilder builder) {
        return player("player.PlayerCreated", created(true)).toPact(builder, "player.PlayerCreated v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact playerCreatedWithoutAvatar(MessagePactBuilder builder) {
        return player("player.PlayerCreated", created(false)).toPact(builder, "player.PlayerCreated v1: avatarUrl null");
    }

    @Pact(consumer = "home-view-service")
    V4Pact profileUpdated(MessagePactBuilder builder) {
        return player("player.PlayerProfileUpdated", updated(true)).toPact(builder, "player.PlayerProfileUpdated v1");
    }

    @Pact(consumer = "home-view-service")
    V4Pact profileUpdatedWithoutAvatar(MessagePactBuilder builder) {
        return player("player.PlayerProfileUpdated", updated(false))
                .toPact(builder, "player.PlayerProfileUpdated v1: avatarUrl null");
    }

    @Test
    @PactTestFor(pactMethod = "playerCreated")
    void aCreatedPlayerIsProjected(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        PlayerCreatedFact fact = port.only("playerCreated", PlayerCreatedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
        assertThat(fact.displayName()).isEqualTo("skyline_ops");
        assertThat(fact.avatarUrl()).isEqualTo(AVATAR);
        assertThat(fact.rank()).isEqualTo(1);
    }

    @Test
    @PactTestFor(pactMethod = "playerCreatedWithoutAvatar")
    void aCreatedPlayerWithoutAvatarHasNone(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(port.only("playerCreated", PlayerCreatedFact.class).avatarUrl()).isNull();
    }

    @Test
    @PactTestFor(pactMethod = "profileUpdated")
    void anUpdatedProfileIsProjected(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        PlayerProfileUpdatedFact fact = port.only("playerProfileUpdated", PlayerProfileUpdatedFact.class);
        assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
        assertThat(fact.displayName()).isEqualTo("Skyline Ops");
        assertThat(fact.avatarUrl()).isEqualTo(AVATAR);
    }

    @Test
    @PactTestFor(pactMethod = "profileUpdatedWithoutAvatar")
    void aRemovedAvatarIsNull(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(port.only("playerProfileUpdated", PlayerProfileUpdatedFact.class).avatarUrl()).isNull();
    }
}
