package com.airlinemanager.auth.application.port.in;

import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.Username;

import java.util.Objects;

public record RegisterUserCommand(Username username, EmailAddress email, Password password) {

    public RegisterUserCommand {
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(password, "password");
    }
}
