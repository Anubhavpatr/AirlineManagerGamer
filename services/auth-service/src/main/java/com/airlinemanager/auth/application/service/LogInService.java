package com.airlinemanager.auth.application.service;

import com.airlinemanager.auth.application.port.in.AuthenticatedUser;
import com.airlinemanager.auth.application.port.in.LogInCommand;
import com.airlinemanager.auth.application.port.in.LogInUseCase;
import com.airlinemanager.auth.application.port.out.AccessTokenIssuer;
import com.airlinemanager.auth.application.port.out.PasswordHasher;
import com.airlinemanager.auth.application.port.out.UserAccountRepository;
import com.airlinemanager.auth.domain.exception.InvalidCredentialsException;
import com.airlinemanager.auth.domain.model.UserAccount;
import org.springframework.transaction.annotation.Transactional;

public class LogInService implements LogInUseCase {

    private final UserAccountRepository userAccounts;
    private final PasswordHasher passwordHasher;
    private final AccessTokenIssuer accessTokenIssuer;

    public LogInService(UserAccountRepository userAccounts,
                        PasswordHasher passwordHasher,
                        AccessTokenIssuer accessTokenIssuer) {
        this.userAccounts = userAccounts;
        this.passwordHasher = passwordHasher;
        this.accessTokenIssuer = accessTokenIssuer;
    }

    @Override
    @Transactional(readOnly = true)
    public AuthenticatedUser logIn(LogInCommand command) {
        UserAccount account = userAccounts.findByUsername(command.username())
                .filter(found -> passwordHasher.matches(command.password(), found.passwordHash()))
                .orElseThrow(InvalidCredentialsException::new);

        return new AuthenticatedUser(account.id(), account.username(), accessTokenIssuer.issueFor(account));
    }
}
