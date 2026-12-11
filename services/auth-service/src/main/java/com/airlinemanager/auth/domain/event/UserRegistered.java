package com.airlinemanager.auth.domain.event;

import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** A user account was created. Never carries the password or its hash. */
public record UserRegistered(
        UUID eventId,
        Instant occurredAt,
        UserId userId,
        Username username,
        EmailAddress email
) implements DomainEvent {
}
