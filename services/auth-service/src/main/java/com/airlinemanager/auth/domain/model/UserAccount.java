package com.airlinemanager.auth.domain.model;

import com.airlinemanager.auth.domain.event.UserRegistered;
import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.UUID;

/**
 * Login identity (username, email, password hash). Identity context only: it knows nothing about
 * players or airlines.
 */
public final class UserAccount extends AggregateRoot<UserId> {

    private final UserId id;
    private final Username username;
    private final EmailAddress email;
    private final PasswordHash passwordHash;
    private final Instant registeredAt;
    /** Optimistic-locking version; {@code null} until the account is first saved. */
    private final Long version;

    private UserAccount(UserId id, Username username, EmailAddress email, PasswordHash passwordHash,
                        Instant registeredAt, Long version) {
        this.id = Preconditions.requireNonNull(id, "identity.invalid_user_account", "id is required");
        this.username = Preconditions.requireNonNull(username, "identity.invalid_user_account", "username is required");
        this.email = Preconditions.requireNonNull(email, "identity.invalid_user_account", "email is required");
        this.passwordHash = Preconditions.requireNonNull(passwordHash, "identity.invalid_user_account", "passwordHash is required");
        this.registeredAt = Preconditions.requireNonNull(registeredAt, "identity.invalid_user_account", "registeredAt is required");
        this.version = version;
    }

    /**
     * Registers a new user account and records {@link UserRegistered}. Uniqueness of username and
     * email is checked by the application service (it needs the repository).
     */
    public static UserAccount register(UserId id, Username username, EmailAddress email,
                                       PasswordHash passwordHash, Instant now) {
        UserAccount account = new UserAccount(id, username, email, passwordHash, now, null);
        account.registerEvent(new UserRegistered(UUID.randomUUID(), now, id, username, email));
        return account;
    }

    /** Rehydrates from persistence. Records no events. */
    public static UserAccount restore(UserId id, Username username, EmailAddress email,
                                      PasswordHash passwordHash, Instant registeredAt, Long version) {
        return new UserAccount(id, username, email, passwordHash, registeredAt, version);
    }

    @Override
    public UserId id() {
        return id;
    }

    public Username username() {
        return username;
    }

    public EmailAddress email() {
        return email;
    }

    public PasswordHash passwordHash() {
        return passwordHash;
    }

    public Instant registeredAt() {
        return registeredAt;
    }

    public Long version() {
        return version;
    }
}
