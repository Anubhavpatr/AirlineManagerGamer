package com.airlinemanager.auth.domain;

import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.PasswordHash;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueObjectTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"ab", " pilot", "pilot ", "   "})
    void rejectsInvalidUsernames(String value) {
        assertThatThrownBy(() -> new Username(value))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("identity.invalid_username"));
    }

    @Test
    void usernameLengthBounds() {
        assertThat(new Username("abc").value()).isEqualTo("abc");
        assertThat(new Username("a".repeat(50)).value()).hasSize(50);
        assertThatThrownBy(() -> new Username("a".repeat(51))).isInstanceOf(InvariantViolationException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"no-at-sign", "a@b", "a b@c.de", "a@@b.de"})
    void rejectsInvalidEmails(String value) {
        assertThatThrownBy(() -> new EmailAddress(value))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("identity.invalid_email"));
    }

    @Test
    void acceptsValidEmail() {
        assertThat(new EmailAddress("pilot1@example.com").value()).isEqualTo("pilot1@example.com");
    }

    @Test
    void passwordLengthBoundsAndToStringHidesValue() {
        assertThatThrownBy(() -> new Password("short")).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("identity.invalid_password"));
        assertThatThrownBy(() -> new Password("x".repeat(101))).isInstanceOf(InvariantViolationException.class);
        assertThat(new Password("s3cret-pass").toString()).doesNotContain("s3cret");
        assertThat(new PasswordHash("$2a$hash").toString()).doesNotContain("$2a$hash");
    }

    @Test
    void userIdParsesUuidOrFailsWithCode() {
        assertThat(UserId.of("6f1c2b8e-1f7a-4c3e-9b52-0a1d2e3f4a5b").toString())
                .isEqualTo("6f1c2b8e-1f7a-4c3e-9b52-0a1d2e3f4a5b");
        assertThatThrownBy(() -> UserId.of("42")).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("identity.invalid_user_id"));
    }
}
