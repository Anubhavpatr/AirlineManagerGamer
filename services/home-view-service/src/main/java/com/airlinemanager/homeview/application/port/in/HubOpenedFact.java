package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeHub;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code network.HubOpened} v1 ({@code runwayCategory}, {@code free} and {@code price} are not kept). */
public record HubOpenedFact(UUID eventId, Instant occurredAt, HomeHub hub) {

    public HubOpenedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(hub, "hub");
    }
}
