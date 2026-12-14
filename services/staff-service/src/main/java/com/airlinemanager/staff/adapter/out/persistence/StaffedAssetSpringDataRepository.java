package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface StaffedAssetSpringDataRepository extends JpaRepository<StaffedAssetJpaEntity, StaffedAssetJpaEntity.Key> {

    /** Native so that a second insert of an asset does not mark the transaction rollback-only: the PK decides. */
    @Modifying
    @Query(value = "INSERT INTO staffed_asset (kind, asset_id, player_id, jobs, removed, changed_at)"
            + " VALUES (:kind, :assetId, :playerId, :jobs, :removed, :changedAt) ON CONFLICT (kind, asset_id) DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(@Param("kind") String kind, @Param("assetId") String assetId, @Param("playerId") UUID playerId,
                       @Param("jobs") int jobs, @Param("removed") boolean removed,
                       @Param("changedAt") Instant changedAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM StaffedAssetJpaEntity a WHERE a.kind = :kind AND a.assetId = :assetId")
    Optional<StaffedAssetJpaEntity> findForUpdate(@Param("kind") String kind, @Param("assetId") String assetId);
}
