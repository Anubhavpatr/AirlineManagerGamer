package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * What the Home screen knows about one hub of the Network context (CQRS projection, not an
 * aggregate). A hub is unknown or open; there is no closing event yet (ADR 0014).
 *
 * <p>Rules, as for routes (ADR 0009): a {@code HubOpened} that occurred before the last applied one
 * is stale and ignored (ADR 0004 decision 1); one that occurred at the same time or later replaces
 * the hub (last writer wins).
 */
public final class HubProjection {

    private static final String INVALID = "home.invalid_hub_projection";

    private final HubId hubId;
    private HomeHub hub;
    private Instant eventAt;

    private HubProjection(HubId hubId, HomeHub hub, Instant eventAt) {
        this.hubId = Preconditions.requireNonNull(hubId, INVALID, "Hub id is required");
        this.hub = hub;
        this.eventAt = eventAt;
    }

    /** A hub nothing has been projected for yet. */
    public static HubProjection unknown(HubId hubId) {
        return new HubProjection(hubId, null, null);
    }

    public static HubProjection restore(HomeHub hub, Instant eventAt) {
        Preconditions.requireNonNull(hub, INVALID, "Hub is required");
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
        return new HubProjection(hub.id(), hub, eventAt);
    }

    /** From {@code network.HubOpened}: shows or replaces the hub. @return false if ignored (stale) */
    public boolean hubOpened(HomeHub opened, Instant occurredAt) {
        Preconditions.requireNonNull(opened, INVALID, "Hub is required");
        Preconditions.require(opened.id().equals(hubId), INVALID, "Hub id does not match");
        Preconditions.requireNonNull(occurredAt, "home.invalid_event", "occurredAt is required");
        if (eventAt != null && occurredAt.isBefore(eventAt)) {
            return false;
        }
        hub = opened;
        eventAt = occurredAt;
        return true;
    }

    public HubId hubId() { return hubId; }
    /** The hub as the Home screen shows it; empty while unknown. */
    public Optional<HomeHub> hub() { return Optional.ofNullable(hub); }
    public Optional<Instant> eventAt() { return Optional.ofNullable(eventAt); }
}
