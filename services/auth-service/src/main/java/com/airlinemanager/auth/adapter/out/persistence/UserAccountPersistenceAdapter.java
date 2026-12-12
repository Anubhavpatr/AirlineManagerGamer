package com.airlinemanager.auth.adapter.out.persistence;

import com.airlinemanager.auth.application.port.out.UserAccountRepository;
import com.airlinemanager.auth.domain.exception.EmailAlreadyRegisteredException;
import com.airlinemanager.auth.domain.exception.UsernameAlreadyTakenException;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.PasswordHash;
import com.airlinemanager.auth.domain.model.UserAccount;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.Optional;

@Repository
class UserAccountPersistenceAdapter implements UserAccountRepository {

    static final String USERNAME_LOCK_NAMESPACE = "identity.username";
    static final String EMAIL_LOCK_NAMESPACE = "identity.email";

    private final UserAccountSpringDataRepository repository;
    private final EntityManager entityManager;
    private final Clock clock;

    UserAccountPersistenceAdapter(UserAccountSpringDataRepository repository, EntityManager entityManager, Clock clock) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public UserId nextId() {
        return new UserId(UuidV7.generate(clock));
    }

    /** Always username before email: a fixed order means two registrations cannot deadlock. */
    @Override
    public void lockForRegistration(Username username, EmailAddress email) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(USERNAME_LOCK_NAMESPACE, username.value()));
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(EMAIL_LOCK_NAMESPACE, email.value()));
    }

    @Override
    public UserAccount save(UserAccount account) {
        try {
            return toDomain(repository.saveAndFlush(toEntity(account)));
        } catch (DataIntegrityViolationException e) {
            // Safety net behind lockForRegistration, e.g. a caller that skipped the lock.
            String detail = String.valueOf(e.getMostSpecificCause().getMessage());
            if (detail.contains("users_username_key")) {
                throw new UsernameAlreadyTakenException();
            }
            if (detail.contains("users_email_key")) {
                throw new EmailAlreadyRegisteredException();
            }
            throw e;
        }
    }

    @Override
    public Optional<UserAccount> findByUsername(Username username) {
        return repository.findByUsername(username.value()).map(UserAccountPersistenceAdapter::toDomain);
    }

    @Override
    public boolean existsByUsername(Username username) {
        return repository.existsByUsername(username.value());
    }

    @Override
    public boolean existsByEmail(EmailAddress email) {
        return repository.existsByEmail(email.value());
    }

    private static UserAccountJpaEntity toEntity(UserAccount account) {
        return UserAccountJpaEntity.newRow(
                account.id().value(),
                account.username().value(),
                account.email().value(),
                account.passwordHash().value(),
                account.registeredAt());
    }

    private static UserAccount toDomain(UserAccountJpaEntity entity) {
        return UserAccount.restore(
                new UserId(entity.getId()),
                new Username(entity.getUsername()),
                new EmailAddress(entity.getEmail()),
                new PasswordHash(entity.getPasswordHash()),
                entity.getCreatedAt());
    }
}
