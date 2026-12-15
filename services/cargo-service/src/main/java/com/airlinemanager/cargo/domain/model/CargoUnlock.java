package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * One thing research opened for a player: {@link #CARGO} (the player may use cargo) or one end of a cargo service
 * ({@code <SERVICE_ID>:PREMIUM} or {@code <SERVICE_ID>:BUDGET}). Never taken back.
 */
public record CargoUnlock(PlayerId playerId, String ref, String researchId, Instant completedAt) {

    public static final String INVALID = "cargo.invalid_unlock";
    /** The unlock of cargo itself. */
    public static final String CARGO = "CARGO";

    public CargoUnlock {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonBlank(ref, INVALID, "ref is required");
        Preconditions.requireNonBlank(researchId, INVALID, "researchId is required");
        Preconditions.requireNonNull(completedAt, INVALID, "completedAt is required");
    }

    public static CargoUnlock cargo(PlayerId playerId, String researchId, Instant completedAt) {
        return new CargoUnlock(playerId, CARGO, researchId, completedAt);
    }

    public static CargoUnlock service(PlayerId playerId, CargoServiceId serviceId, ServiceSide side, String researchId,
                                      Instant completedAt) {
        return new CargoUnlock(playerId, ref(serviceId, side), researchId, completedAt);
    }

    public static String ref(CargoServiceId serviceId, ServiceSide side) {
        return serviceId.name() + ":" + side.name();
    }

    public boolean isCargo() {
        return CARGO.equals(ref);
    }
}
