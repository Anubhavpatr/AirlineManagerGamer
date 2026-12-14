package com.airlinemanager.staff.application.port.out;

import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.StaffedAsset;

import java.time.Instant;
import java.util.Optional;

/** {@code staffed_asset}: the replica of the player's hubs, routes and aircraft with their jobs (and tombstones). */
public interface StaffedAssets {

    /** {@code INSERT … ON CONFLICT DO NOTHING} on {@code (kind, asset_id)}; {@code true} if this call inserted it. */
    boolean insertIfAbsent(StaffedAsset asset);

    /** The asset's row under {@code PESSIMISTIC_WRITE}. */
    Optional<StaffedAsset> findForUpdate(AssetKind kind, String assetId);

    /** Marks the (locked) row removed: it becomes a tombstone. */
    void markRemoved(AssetKind kind, String assetId, Instant now);
}
