package com.airlinemanager.auth.adapter.out.security;

import com.airlinemanager.auth.application.port.out.PasswordHasher;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.PasswordHash;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public class BCryptPasswordHasher implements PasswordHasher {

    public static final int MIN_COST = 10;

    private final BCryptPasswordEncoder encoder;

    public BCryptPasswordHasher(int cost) {
        if (cost < MIN_COST) {
            throw new IllegalArgumentException("BCrypt cost must be >= " + MIN_COST);
        }
        this.encoder = new BCryptPasswordEncoder(cost);
    }

    @Override
    public PasswordHash hash(Password password) {
        return new PasswordHash(encoder.encode(password.value()));
    }

    @Override
    public boolean matches(Password password, PasswordHash hash) {
        return encoder.matches(password.value(), hash.value());
    }
}
