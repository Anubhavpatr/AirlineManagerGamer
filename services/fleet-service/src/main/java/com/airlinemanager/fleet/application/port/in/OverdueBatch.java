package com.airlinemanager.fleet.application.port.in;

/**
 * Result of one payment-timeout mini transaction: how many aircraft it claimed with
 * {@code FOR UPDATE SKIP LOCKED} and how many money requests it expired after the domain re-check.
 */
public record OverdueBatch(int claimed, int expired) {

    public OverdueBatch {
        if (claimed < 0 || expired < 0 || expired > claimed) {
            throw new IllegalArgumentException("Invalid batch result " + claimed + "/" + expired);
        }
    }
}
