package com.airlinemanager.wallet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.regex.Pattern;

/**
 * Why money moves, in the asker's words: a lowercase dotted code such as {@code route.open}.
 * The Wallet context does not interpret it; it is carried into the answer for players' history
 * and for the asker.
 */
public record Reason(String value) {

    public static final String INVALID = "wallet.invalid_reason";
    public static final int MAX_LENGTH = 100;
    private static final Pattern FORMAT = Pattern.compile("[a-z][a-z0-9_]*(\\.[a-z0-9_]+)*");

    public Reason {
        Preconditions.requireNonNull(value, INVALID, "Reason is required");
        Preconditions.require(value.length() <= MAX_LENGTH && FORMAT.matcher(value).matches(), INVALID,
                "Reason must be a lowercase dotted code of at most " + MAX_LENGTH + " characters, e.g. route.open");
    }

    @Override
    public String toString() {
        return value;
    }
}
