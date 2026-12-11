package com.airlinemanager.auth.application.port.out;

import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.PasswordHash;

public interface PasswordHasher {

    PasswordHash hash(Password password);

    boolean matches(Password password, PasswordHash hash);
}
