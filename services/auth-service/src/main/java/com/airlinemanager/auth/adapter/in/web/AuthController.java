package com.airlinemanager.auth.adapter.in.web;

import com.airlinemanager.auth.application.port.in.LogInCommand;
import com.airlinemanager.auth.application.port.in.LogInUseCase;
import com.airlinemanager.auth.application.port.in.RegisterUserCommand;
import com.airlinemanager.auth.application.port.in.RegisterUserUseCase;
import com.airlinemanager.auth.domain.exception.InvalidCredentialsException;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.Username;
import com.airlinemanager.domaincore.InvariantViolationException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {

    private final RegisterUserUseCase registerUser;
    private final LogInUseCase logIn;

    AuthController(RegisterUserUseCase registerUser, LogInUseCase logIn) {
        this.registerUser = registerUser;
        this.logIn = logIn;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        RegisterUserCommand command = new RegisterUserCommand(
                new Username(request.username()),
                new EmailAddress(request.email()),
                new Password(request.password()));
        return AuthResponse.from(registerUser.register(command));
    }

    @PostMapping("/login")
    AuthResponse login(@Valid @RequestBody LoginRequest request) {
        LogInCommand command;
        try {
            command = new LogInCommand(new Username(request.username()), new Password(request.password()));
        } catch (InvariantViolationException e) {
            // A malformed username/password can't match any account. Same answer as a wrong
            // password, so login errors never reveal anything about existing accounts.
            throw new InvalidCredentialsException();
        }
        return AuthResponse.from(logIn.logIn(command));
    }
}
