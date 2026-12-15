package com.airlinemanager.cargo.domain.model;

/** The six cargo services, in catalogue order (round 13 brief C-c; names ours). */
public enum CargoServiceId {
    PRIORITY_RAMP,
    COLD_CHAIN,
    BONDED_WAREHOUSE,
    BROKER_NETWORK,
    RATE_DESK,
    NIGHT_FREIGHTER_SLOTS;

    /** The service named exactly {@code raw}, or {@code null}. */
    public static CargoServiceId parseOrNull(String raw) {
        for (CargoServiceId id : values()) {
            if (id.name().equals(raw)) {
                return id;
            }
        }
        return null;
    }
}
