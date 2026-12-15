package com.airlinemanager.cargo.domain.model;

/**
 * The two cargo characteristics (ADR 0044; two of them and 0..1,000 from the source, the names ours): {@link #TRANSIT}
 * (how fast goods arrive) moves the revenue, {@link #COVERAGE} (how well the offer fits shippers) the captured demand.
 */
public enum CargoCharacteristic {
    TRANSIT,
    COVERAGE
}
