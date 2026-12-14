package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * One row of the {@code staffed_asset} replica (round 10 brief, A; not an aggregate): the jobs a hub, route or
 * aircraft brings. {@code removed}: the route was closed or the aircraft sold (hubs never close); a removed row is a
 * tombstone, so a late open of the same asset is ignored.
 */
public record StaffedAsset(PlayerId playerId, AssetKind kind, String assetId, int jobs, boolean removed,
                           Instant changedAt) {

    public static final String INVALID = "staff.invalid_asset";

    public StaffedAsset {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(kind, INVALID, "kind is required");
        Preconditions.requireNonBlank(assetId, INVALID, "assetId is required");
        Preconditions.require(jobs >= 0, INVALID, "jobs must not be negative");
        Preconditions.requireNonNull(changedAt, INVALID, "changedAt is required");
    }

    public static StaffedAsset open(PlayerId playerId, AssetKind kind, String assetId, int jobs, Instant now) {
        return new StaffedAsset(playerId, kind, assetId, jobs, false, now);
    }

    /** The tombstone of an asset removed before its open was seen: it brings no jobs. */
    public static StaffedAsset tombstone(PlayerId playerId, AssetKind kind, String assetId, Instant now) {
        return new StaffedAsset(playerId, kind, assetId, 0, true, now);
    }

    /** The jobs it still brings (0 once removed). */
    public int activeJobs() {
        return removed ? 0 : jobs;
    }
}
