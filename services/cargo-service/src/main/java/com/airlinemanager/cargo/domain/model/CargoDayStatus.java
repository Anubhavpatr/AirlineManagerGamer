package com.airlinemanager.cargo.domain.model;

/** {@code PENDING}: waiting for the wallet; {@code UNPAID}: the wallet refused the loss (not asked again). */
public enum CargoDayStatus {
    PENDING,
    SETTLED,
    UNPAID
}
