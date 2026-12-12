package com.airlinemanager.player.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.player.application.port.out.PlayerRepository;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.Player;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class PlayerPersistenceAdapter implements PlayerRepository {

    static final String CREATE_LOCK_NAMESPACE = "player.create";

    private final PlayerSpringDataRepository repository;
    private final EntityManager entityManager;

    PlayerPersistenceAdapter(PlayerSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Player> findById(PlayerId id) {
        return repository.findById(id.value()).map(PlayerPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Player> findByIdForUpdate(PlayerId id) {
        return repository.findByIdForUpdate(id.value()).map(PlayerPersistenceAdapter::toDomain);
    }

    @Override
    public void lockForCreation(PlayerId id) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(CREATE_LOCK_NAMESPACE, id.toString()));
    }

    @Override
    public boolean exists(PlayerId id) {
        return repository.existsById(id.value());
    }

    /**
     * Updates the managed row when the player was loaded in this transaction (findByIdForUpdate
     * put it in the persistence context, so no extra query); otherwise inserts a new row.
     */
    @Override
    public Player save(Player player) {
        PlayerJpaEntity entity = repository.findById(player.id().value())
                .orElseGet(() -> PlayerJpaEntity.newRow(player.id().value()));
        entity.apply(
                player.displayName().value(),
                player.avatarUrl().map(AvatarUrl::value).orElse(null),
                player.rank().value(),
                player.createdAt(),
                player.updatedAt());
        return toDomain(repository.saveAndFlush(entity));
    }

    private static Player toDomain(PlayerJpaEntity e) {
        return Player.restore(
                new PlayerId(e.getId()),
                new DisplayName(e.getDisplayName()),
                e.getAvatarUrl() == null ? null : new AvatarUrl(e.getAvatarUrl()),
                new Rank(e.getRank()),
                e.getCreatedAt(),
                e.getUpdatedAt());
    }
}
