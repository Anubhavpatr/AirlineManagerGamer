package com.airlinemanager.fleet.domain.model;

/** Why an aircraft left its route. {@link #code()} is the published value. */
public enum UnassignReason {
    /** The player unassigned or reassigned it. */
    PLAYER("player"),
    /** Its route was closed in the Network context. */
    ROUTE_CLOSED("route_closed"),
    /** Its wear reached the take-off limit. */
    WORN_OUT("worn_out");

    private final String code;

    UnassignReason(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
