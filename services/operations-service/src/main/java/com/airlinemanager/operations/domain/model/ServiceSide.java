package com.airlinemanager.operations.domain.model;

/**
 * A side of a service's scale (round 11 brief S-a, ours): {@link #PREMIUM} is the positive side (+2 locked until
 * researched), {@link #BUDGET} the negative one (−2 locked until researched).
 */
public enum ServiceSide {
    PREMIUM, BUDGET;

    /** The side a locked setting ({@code ±2}) belongs to. */
    public static ServiceSide of(int setting) {
        return setting > 0 ? PREMIUM : BUDGET;
    }

    /** The side with this name, or {@code null} for an unknown one (a consumer ignores it). */
    public static ServiceSide parseOrNull(String name) {
        for (ServiceSide s : values()) {
            if (s.name().equals(name)) {
                return s;
            }
        }
        return null;
    }
}
