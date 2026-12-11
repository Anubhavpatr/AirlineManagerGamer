package com.airlinemanager.auth.application.service;

import com.airlinemanager.auth.application.port.in.AuthenticatedUser;
import com.airlinemanager.auth.application.port.in.RegisterUserCommand;
import com.airlinemanager.auth.application.port.in.RegisterUserUseCase;
import com.airlinemanager.auth.application.port.out.AccessTokenIssuer;
import com.airlinemanager.auth.application.port.out.PasswordHasher;
import com.airlinemanager.auth.application.port.out.UserAccountRepository;
import com.airlinemanager.auth.domain.exception.EmailAlreadyRegisteredException;
import com.airlinemanager.auth.domain.exception.UsernameAlreadyTakenException;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class RegisterUserService implements RegisterUserUseCase {

    private final UserAccountRepository userAccounts;
    private final PasswordHasher passwordHasher;
    private final AccessTokenIssuer accessTokenIssuer;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public RegisterUserService(UserAccountRepository userAccounts,
                               PasswordHasher passwordHasher,
                               AccessTokenIssuer accessTokenIssuer,
                               DomainEventPublisher eventPublisher,
                               Clock clock) {
        this.userAccounts = userAccounts;
        this.passwordHasher = passwordHasher;
        this.accessTokenIssuer = accessTokenIssuer;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** The account row and its outbox row commit together, or neither does. */
    @Override
    @Transactional
    public AuthenticatedUser register(RegisterUserCommand command) {
        // Serialises concurrent registrations of the same username/email, so the checks below
        // are reliable and the second request gets a clean "taken" error.
        userAccounts.lockForRegistration(command.username(), command.email());

        if (userAccounts.existsByUsername(command.username())) {
            throw new UsernameAlreadyTakenException();
        }
        if (userAccounts.existsByEmail(command.email())) {
            throw new EmailAlreadyRegisteredException();
        }

        UserAccount account = UserAccount.register(
                userAccounts.nextId(),
                command.username(),
                command.email(),
                passwordHasher.hash(command.password()),
                clock.instant());

        UserAccount saved = userAccounts.save(account);
        eventPublisher.publish(account.pullDomainEvents());

        return new AuthenticatedUser(saved.id(), saved.username(), accessTokenIssuer.issueFor(saved));
    }
}
