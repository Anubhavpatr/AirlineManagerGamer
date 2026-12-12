package com.airlinemanager.fleet.application.port.in;

/**
 * Result of one delivery mini transaction: how many aircraft it claimed with
 * {@code FOR UPDATE SKIP LOCKED} and how many it delivered after the domain re-check.
 */
public record DeliveryBatch(int claimed, int delivered) {

    public DeliveryBatch {
        if (claimed < 0 || delivered < 0 || delivered > claimed) {
            throw new IllegalArgumentException("Invalid batch result " + claimed + "/" + delivered);
        }
    }
}
