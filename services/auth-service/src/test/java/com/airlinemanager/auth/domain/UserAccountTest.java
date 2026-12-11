package com.airlinemanager.auth.domain;

import com.airlinemanager.auth.domain.event.UserRegistered;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.PasswordHash;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UserAccountTest {

    static final Instant NOW = Instant.parse("2026-12-11T04:14:51Z");

    @Test
    void registerRecordsUserRegisteredWithoutPasswordData() {
        UserId id = new UserId(UUID.randomUUID());
        UserAccount account = UserAccount.register(id, new Username("pilot1"),
                new EmailAddress("pilot1@example.com"), new PasswordHash("$2a$hash"), NOW);

        assertThat(account.id()).isEqualTo(id);
        assertThat(account.registeredAt()).isEqualTo(NOW);
        assertThat(account.pullDomainEvents()).singleElement()
                .isInstanceOfSatisfying(UserRegistered.class, e -> {
                    assertThat(e.userId()).isEqualTo(id);
                    assertThat(e.username().value()).isEqualTo("pilot1");
                    assertThat(e.email().value()).isEqualTo("pilot1@example.com");
                    assertThat(e.occurredAt()).isEqualTo(NOW);
                    assertThat(e.eventId()).isNotNull();
                    assertThat(e.toString()).doesNotContain("$2a$hash");
                });
    }

    @Test
    void restoreRecordsNoEvents() {
        UserAccount account = UserAccount.restore(new UserId(UUID.randomUUID()), new Username("pilot1"),
                new EmailAddress("pilot1@example.com"), new PasswordHash("$2a$hash"), NOW);

        assertThat(account.pullDomainEvents()).isEmpty();
    }
}
