package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.util.UUID;

/**
 * An asset event as this context reads it: {@code HubOpened}, {@code RouteOpened}, {@code AircraftDelivered}
 * (opened, with the jobs it brings) or {@code RouteClosed}, {@code AircraftSold} (removed, {@code jobs} 0).
 */
public record AssetFact(UUID eventId, PlayerId playerId, AssetKind kind, String assetId, int jobs) {
}
