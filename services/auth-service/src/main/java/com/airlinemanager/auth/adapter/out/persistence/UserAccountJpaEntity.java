package com.airlinemanager.auth.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of {@code users}. Not the domain model: {@link UserAccountPersistenceAdapter} maps
 * it to and from {@code UserAccount}. Concurrency control is pessimistic (ADR 0001), so there is
 * no {@code @Version} column.
 */
@Entity
@Table(name = "users")
class UserAccountJpaEntity implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Ids are assigned by the application, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected UserAccountJpaEntity() {
    }

    static UserAccountJpaEntity newRow(UUID id, String username, String email, String passwordHash, Instant createdAt) {
        UserAccountJpaEntity e = new UserAccountJpaEntity();
        e.id = id;
        e.username = username;
        e.email = email;
        e.passwordHash = passwordHash;
        e.createdAt = createdAt;
        e.isNew = true;
        return e;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return id; }

    @Override
    public boolean isNew() { return isNew; }

    String getUsername() { return username; }
    String getEmail() { return email; }
    String getPasswordHash() { return passwordHash; }
    Instant getCreatedAt() { return createdAt; }
}
