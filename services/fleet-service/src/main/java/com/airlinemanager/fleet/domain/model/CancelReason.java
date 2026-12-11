package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.regex.Pattern;

/**
 * Why a money request failed (an order cancelled, a check rejected): a lowercase dotted code, either
 * the wallet's rejection code (e.g. {@value #INSUFFICIENT_FUNDS}) or {@value #PAYMENT_TIMEOUT}.
 */
public record CancelReason(String code) {

    public static final String INVALID = "fleet.invalid_cancel_reason";
    public static final String INSUFFICIENT_FUNDS = "wallet.insufficient_funds";
    public static final String PAYMENT_TIMEOUT = "fleet.payment_timeout";
    private static final Pattern FORMAT = Pattern.compile("[a-z][a-z0-9_]*(\\.[a-z0-9_]+)*");

    public static final CancelReason TIMEOUT = new CancelReason(PAYMENT_TIMEOUT);

    public CancelReason {
        Preconditions.require(code != null && code.length() <= 100 && FORMAT.matcher(code).matches(), INVALID,
                "Cancel reason must be a lowercase dotted code of at most 100 characters");
    }

    @Override
    public String toString() {
        return code;
    }
}
