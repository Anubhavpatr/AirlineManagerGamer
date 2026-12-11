package com.airlinemanager.auth.application.port.in;

public interface RegisterUserUseCase {

    /** Creates a user account, publishes {@code UserRegistered} and returns an access token. */
    AuthenticatedUser register(RegisterUserCommand command);
}
