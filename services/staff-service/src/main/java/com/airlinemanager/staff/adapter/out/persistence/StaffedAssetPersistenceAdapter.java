package com.airlinemanager.staff.adapter.out.persistence;

import com.airlinemanager.staff.application.port.out.StaffedAssets;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffedAsset;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

/** {@link StaffedAssets} on {@code staffed_asset} (V1). */
@Repository
class StaffedAssetPersistenceAdapter implements StaffedAssets {

    private final StaffedAssetSpringDataRepository repository;

    StaffedAssetPersistenceAdapter(StaffedAssetSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(StaffedAsset a) {
        return repository.insertIfAbsent(a.kind().name(), a.assetId(), a.playerId().value(), a.jobs(), a.removed(),
                a.changedAt()) == 1;
    }

    @Override
    public Optional<StaffedAsset> findForUpdate(AssetKind kind, String assetId) {
        return repository.findForUpdate(kind.name(), assetId).map(StaffedAssetPersistenceAdapter::toDomain);
    }

    @Override
    public void markRemoved(AssetKind kind, String assetId, Instant now) {
        StaffedAssetJpaEntity row = repository.findById(new StaffedAssetJpaEntity.Key(kind.name(), assetId))
                .orElseThrow(() -> new IllegalStateException("No staffed_asset " + kind + " " + assetId));
        row.markRemoved(now);
        repository.saveAndFlush(row);
    }

    private static StaffedAsset toDomain(StaffedAssetJpaEntity e) {
        return new StaffedAsset(new PlayerId(e.getPlayerId()), AssetKind.valueOf(e.getKind()), e.getAssetId(),
                e.getJobs(), e.isRemoved(), e.getChangedAt());
    }
}
