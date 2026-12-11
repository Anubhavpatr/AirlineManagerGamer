package com.airlinemanager.auth.application;

import com.airlinemanager.auth.application.InMemoryFakes.FakeAccessTokenIssuer;
import com.airlinemanager.auth.application.InMemoryFakes.FakePasswordHasher;
import com.airlinemanager.auth.application.InMemoryFakes.InMemoryUserAccountRepository;
import com.airlinemanager.auth.application.InMemoryFakes.RecordingDomainEventPublisher;
import com.airlinemanager.auth.application.port.in.AuthenticatedUser;
import com.airlinemanager.auth.application.port.in.RegisterUserCommand;
import com.airlinemanager.auth.application.service.RegisterUserService;
import com.airlinemanager.auth.domain.event.UserRegistered;
import com.airlinemanager.auth.domain.exception.EmailAlreadyRegisteredException;
import com.airlinemanager.auth.domain.exception.UsernameAlreadyTakenException;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.auth.domain.model.Username;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegisterUserServiceTest {

    static final Instant NOW = Instant.parse("2026-12-11T04:14:51Z");

    final InMemoryUserAccountRepository repository = new InMemoryUserAccountRepository();
    final RecordingDomainEventPublisher publisher = new RecordingDomainEventPublisher();
    final RegisterUserService service = new RegisterUserService(repository, new FakePasswordHasher(),
            new FakeAccessTokenIssuer(), publisher, Clock.fixed(NOW, ZoneOffset.UTC));

    static RegisterUserCommand command(String username, String email) {
        return new RegisterUserCommand(new Username(username), new EmailAddress(email), new Password("correct-horse"));
    }

    @Test
    void registersUserAccountPublishesEventAndReturnsToken() {
        AuthenticatedUser result = service.register(command("pilot1", "pilot1@example.com"));

        UserAccount saved = repository.accounts.get(result.userId());
        assertThat(saved.passwordHash().value()).isEqualTo("hashed:correct-horse");
        assertThat(saved.registeredAt()).isEqualTo(NOW);
        assertThat(result.username().value()).isEqualTo("pilot1");
        assertThat(result.accessToken()).isEqualTo("token-for-" + result.userId());
        assertThat(publisher.published).singleElement()
                .isInstanceOfSatisfying(UserRegistered.class, e -> assertThat(e.userId()).isEqualTo(result.userId()));
    }

    @Test
    void takesTheRegistrationLockBeforeChecking() {
        service.register(command("pilot1", "pilot1@example.com"));

        assertThat(repository.locks).containsExactly("pilot1|pilot1@example.com");
    }

    @Test
    void rejectsTakenUsernameWithoutPublishing() {
        service.register(command("pilot1", "pilot1@example.com"));
        publisher.published.clear();

        assertThatThrownBy(() -> service.register(command("pilot1", "other@example.com")))
                .isInstanceOf(UsernameAlreadyTakenException.class);
        assertThat(publisher.published).isEmpty();
        assertThat(repository.accounts).hasSize(1);
    }

    @Test
    void rejectsRegisteredEmailWithoutPublishing() {
        service.register(command("pilot1", "pilot1@example.com"));
        publisher.published.clear();

        assertThatThrownBy(() -> service.register(command("pilot2", "pilot1@example.com")))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        assertThat(publisher.published).isEmpty();
    }
}
