package com.airlinemanager.player.contract.pact;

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
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountCommand;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountUseCase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact player-service ← auth-service (round 9 brief P-c): {@code identity.UserRegistered} v1 creates
 * the player, through the real {@code UserRegisteredListener}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "auth-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class AuthEventsPactTest {

    static final String USER = "22222222-3333-4444-5555-666666666666";

    final List<CreatePlayerForUserAccountCommand> commands = new ArrayList<>();
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.player.adapter.in.messaging.UserRegisteredListener",
            (CreatePlayerForUserAccountUseCase) command -> {
                commands.add(command);
                return CreatePlayerForUserAccountUseCase.Outcome.CREATED;
            }, ContractJson.bootObjectMapper());

    @Pact(consumer = "player-service")
    V4Pact userRegistered(MessagePactBuilder builder) {
        return EnvelopePact.event("identity.UserRegistered", 1)
                .aggregate("UserAccount", USER)
                .topic("identity.user.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("userId", USER)
                        .stringType("username", "skyline_ops"))
                .toPact(builder, "identity.UserRegistered v1");
    }

    @Test
    @PactTestFor(pactMethod = "userRegistered")
    void aRegisteredUserBecomesAPlayer(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(commands).singleElement().satisfies(command -> {
            assertThat(command.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
            assertThat(command.playerId().toString()).isEqualTo(USER);
            assertThat(command.initialDisplayName().value()).isEqualTo("skyline_ops");
        });
    }
}
