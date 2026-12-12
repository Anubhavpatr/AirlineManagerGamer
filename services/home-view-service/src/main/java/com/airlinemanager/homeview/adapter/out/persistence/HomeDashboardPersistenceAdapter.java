package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.PlayerSection;
import com.airlinemanager.homeview.domain.model.WalletSection;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class HomeDashboardPersistenceAdapter implements HomeDashboardRepository {

    static final String PROJECTION_LOCK_NAMESPACE = "home.dashboard";

    private final HomeDashboardSpringDataRepository repository;
    private final EntityManager entityManager;

    HomeDashboardPersistenceAdapter(HomeDashboardSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<HomeDashboard> findById(PlayerId playerId) {
        return repository.findById(playerId.value()).map(HomeDashboardPersistenceAdapter::toDomain);
    }

    @Override
    public void lockForProjection(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PROJECTION_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public HomeDashboard save(HomeDashboard dashboard) {
        HomeDashboardJpaEntity entity = repository.findById(dashboard.playerId().value())
                .orElseGet(() -> HomeDashboardJpaEntity.newRow(dashboard.playerId().value()));
        dashboard.player().ifPresentOrElse(
                p -> entity.applyPlayer(p.displayName(), p.avatarUrl(), p.rank(), dashboard.playerEventAt().orElse(null)),
                () -> entity.applyPlayer(null, null, null, null));
        dashboard.wallet().ifPresentOrElse(
                w -> entity.applyWallet(w.cash(), w.credits(), w.prestige(), w.researchPoints(),
                        dashboard.walletEventAt().orElse(null)),
                () -> entity.applyWallet(null, null, null, null, null));
        entity.touch(dashboard.updatedAt().orElseThrow());
        return toDomain(repository.saveAndFlush(entity));
    }

    private static HomeDashboard toDomain(HomeDashboardJpaEntity e) {
        PlayerSection player = e.getDisplayName() == null ? null
                : new PlayerSection(e.getDisplayName(), e.getAvatarUrl(), e.getRank());
        WalletSection wallet = e.getCash() == null ? null
                : new WalletSection(e.getCash(), e.getCredits(), e.getPrestige(), e.getResearchPoints());
        return HomeDashboard.restore(new PlayerId(e.getId()), player, e.getPlayerEventAt(),
                wallet, e.getWalletEventAt(), e.getUpdatedAt());
    }
}
