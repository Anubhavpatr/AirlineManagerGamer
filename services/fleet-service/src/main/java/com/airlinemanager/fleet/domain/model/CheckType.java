package com.airlinemanager.fleet.domain.model;

/** Maintenance checks. Both are allowed only above the check threshold and are paid through the wallet. */
public enum CheckType {
    /** Light check: wear back to 0. */
    A,
    /** Heavy check: wear back to 0 and the age band back to 1. */
    D
}
