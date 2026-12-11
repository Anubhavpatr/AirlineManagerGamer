package com.airlinemanager.fleet.domain.model;

/**
 * <pre>
 * PENDING ──► PAID | REJECTED | EXPIRED
 * </pre>
 * An {@code EXPIRED} request that is paid after all is refunded once.
 */
public enum RequestState {
    PENDING,
    PAID,
    REJECTED,
    EXPIRED
}
