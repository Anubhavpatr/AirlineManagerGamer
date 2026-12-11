package com.airlinemanager.auth.application.port.out;

import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;

import java.util.Optional;

public interface UserAccountRepository {

    /** Generates the id for a new user account (UUIDv7 in the persistence adapter). */
    UserId nextId();

    /**
     * Saves the account. A concurrent registration with the same username or email is reported as
     * the corresponding domain exception, not as a database error.
     */
    UserAccount save(UserAccount account);

    Optional<UserAccount> findByUsername(Username username);

    boolean existsByUsername(Username username);

    boolean existsByEmail(EmailAddress email);
}
