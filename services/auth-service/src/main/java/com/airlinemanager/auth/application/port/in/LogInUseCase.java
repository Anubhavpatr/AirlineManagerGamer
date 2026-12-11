package com.airlinemanager.auth.application.port.in;

public interface LogInUseCase {

    /** @throws com.airlinemanager.auth.domain.exception.InvalidCredentialsException on any mismatch */
    AuthenticatedUser logIn(LogInCommand command);
}
