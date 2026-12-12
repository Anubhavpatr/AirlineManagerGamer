package com.airlinemanager.network.application.port.in;

/**
 * Result of one payment-timeout mini transaction: how many rows it claimed with
 * {@code FOR UPDATE SKIP LOCKED} and how many of them it cancelled after the domain re-check.
 */
public record OverdueBatch(int claimed, int cancelled) {

    public OverdueBatch {
        if (claimed < 0 || cancelled < 0 || cancelled > claimed) {
            throw new IllegalArgumentException("Invalid batch result " + claimed + "/" + cancelled);
        }
    }
}
