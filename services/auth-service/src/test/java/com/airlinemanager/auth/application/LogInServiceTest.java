package com.airlinemanager.auth.application;

import com.airlinemanager.auth.application.InMemoryFakes.FakeAccessTokenIssuer;
import com.airlinemanager.auth.application.InMemoryFakes.FakePasswordHasher;
import com.airlinemanager.auth.application.InMemoryFakes.InMemoryUserAccountRepository;
import com.airlinemanager.auth.application.port.in.AuthenticatedUser;
import com.airlinemanager.auth.application.port.in.LogInCommand;
import com.airlinemanager.auth.application.service.LogInService;
import com.airlinemanager.auth.domain.exception.InvalidCredentialsException;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.PasswordHash;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LogInServiceTest {

    final InMemoryUserAccountRepository repository = new InMemoryUserAccountRepository();
    final LogInService service = new LogInService(repository, new FakePasswordHasher(), new FakeAccessTokenIssuer());
    final UserId id = new UserId(UUID.randomUUID());

    @BeforeEach
    void existingAccount() {
        repository.save(UserAccount.restore(id, new Username("pilot1"), new EmailAddress("pilot1@example.com"),
                new PasswordHash("hashed:correct-horse"), Instant.EPOCH));
    }

    @Test
    void returnsTokenForCorrectPassword() {
        AuthenticatedUser result = service.logIn(new LogInCommand(new Username("pilot1"), new Password("correct-horse")));

        assertThat(result.userId()).isEqualTo(id);
        assertThat(result.accessToken()).isEqualTo("token-for-" + id);
    }

    @Test
    void wrongPasswordAndUnknownUserFailIdentically() {
        assertThatThrownBy(() -> service.logIn(new LogInCommand(new Username("pilot1"), new Password("wrong-horse"))))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid username or password");
        assertThatThrownBy(() -> service.logIn(new LogInCommand(new Username("nobody"), new Password("correct-horse"))))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid username or password");
    }
}
