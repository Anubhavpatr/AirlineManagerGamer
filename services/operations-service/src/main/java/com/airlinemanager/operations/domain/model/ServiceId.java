package com.airlinemanager.operations.domain.model;

/**
 * The twelve passenger services (round 11 brief S-a; names ours), in catalogue order. Cargo services are not
 * modelled (round 13).
 */
public enum ServiceId {
    DESKS, LOUNGES, BAGGAGE, GATES,
    SEAT_PITCH, CATERING, ENTERTAINMENT, CREW_RATIO,
    STOPOVERS, RAIL_LINKS, CLUB, SAFETY_AUDITS;

    /** The service with this id, or {@code null} for an unknown one. */
    public static ServiceId parseOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        for (ServiceId s : values()) {
            if (s.name().equals(raw)) {
                return s;
            }
        }
        return null;
    }
}
