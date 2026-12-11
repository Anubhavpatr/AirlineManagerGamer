package com.airlinemanager.auth.application;

import com.airlinemanager.auth.application.port.out.AccessTokenIssuer;
import com.airlinemanager.auth.application.port.out.PasswordHasher;
import com.airlinemanager.auth.application.port.out.UserAccountRepository;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.Password;
import com.airlinemanager.auth.domain.model.PasswordHash;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** In-memory implementations of the output ports, for application tests without Spring. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    public static class InMemoryUserAccountRepository implements UserAccountRepository {
        public final Map<UserId, UserAccount> accounts = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public UserId nextId() {
            return new UserId(UUID.randomUUID());
        }

        @Override
        public void lockForRegistration(Username username, EmailAddress email) {
            locks.add(username.value() + "|" + email.value());
        }

        @Override
        public UserAccount save(UserAccount account) {
            accounts.put(account.id(), account);
            return account;
        }

        @Override
        public Optional<UserAccount> findByUsername(Username username) {
            return accounts.values().stream().filter(a -> a.username().equals(username)).findFirst();
        }

        @Override
        public boolean existsByUsername(Username username) {
            return findByUsername(username).isPresent();
        }

        @Override
        public boolean existsByEmail(EmailAddress email) {
            return accounts.values().stream().anyMatch(a -> a.email().equals(email));
        }
    }

    /** Reversible "hash" so tests can assert what was stored. */
    public static class FakePasswordHasher implements PasswordHasher {
        @Override
        public PasswordHash hash(Password password) {
            return new PasswordHash("hashed:" + password.value());
        }

        @Override
        public boolean matches(Password password, PasswordHash hash) {
            return hash.value().equals("hashed:" + password.value());
        }
    }

    public static class FakeAccessTokenIssuer implements AccessTokenIssuer {
        @Override
        public String issueFor(UserAccount account) {
            return "token-for-" + account.id();
        }
    }

    public static class RecordingDomainEventPublisher implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }
    }
}
