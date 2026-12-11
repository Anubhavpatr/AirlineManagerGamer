package com.airlinemanager.auth.application.port.in;

import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.Username;

import java.util.Objects;

public record LogInCommand(Username username, Password password) {

    public LogInCommand {
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(password, "password");
    }
}
