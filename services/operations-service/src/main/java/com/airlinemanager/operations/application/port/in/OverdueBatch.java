package com.airlinemanager.operations.application.port.in;

/** One timeout mini transaction: rows claimed with {@code SKIP LOCKED} and how many were cancelled after the re-check. */
public record OverdueBatch(int claimed, int cancelled) {

    public OverdueBatch {
        if (claimed < 0 || cancelled < 0 || cancelled > claimed) {
            throw new IllegalArgumentException("Invalid batch result " + claimed + "/" + cancelled);
        }
    }
}
