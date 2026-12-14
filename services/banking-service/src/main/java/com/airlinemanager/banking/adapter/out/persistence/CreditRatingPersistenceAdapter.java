package com.airlinemanager.banking.adapter.out.persistence;

import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketRules;
import com.airlinemanager.banking.domain.model.PlayerId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

/**
 * Maps {@link CreditRating}. Lock site (ADR 0019): {@link #lockOrCreate}: {@code INSERT … ON CONFLICT DO NOTHING}
 * (PK backstop for the first insert), then {@code PESSIMISTIC_WRITE} on the row.
 */
@Repository
class CreditRatingPersistenceAdapter implements CreditRatings {

    private final CreditRatingSpringDataRepository repository;
    private final EntityManager entityManager;

    CreditRatingPersistenceAdapter(CreditRatingSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public CreditRating lockOrCreate(PlayerId playerId, Instant now) {
        repository.insertIfAbsent(playerId.value(), MarketRules.START_SCORE, now);
        CreditRatingJpaEntity row = repository.findByIdForUpdate(playerId.value())
                .orElseThrow(() -> new IllegalStateException("No credit_rating row for " + playerId));
        return toDomain(row);
    }

    @Override
    public Optional<CreditRating> find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(CreditRatingPersistenceAdapter::toDomain);
    }

    /** The row is managed (loaded by {@link #lockOrCreate} in this transaction): the change is written by a flush. */
    @Override
    public void save(CreditRating rating) {
        CreditRatingJpaEntity row = repository.findById(rating.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No credit_rating row for " + rating.playerId()));
        row.apply(rating.score(), rating.updatedAt());
        entityManager.flush();
    }

    private static CreditRating toDomain(CreditRatingJpaEntity e) {
        return CreditRating.restore(new PlayerId(e.getPlayerId()), e.getScore(), e.getUpdatedAt());
    }
}
