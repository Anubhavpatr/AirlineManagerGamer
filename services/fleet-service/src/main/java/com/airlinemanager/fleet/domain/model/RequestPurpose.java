package com.airlinemanager.fleet.domain.model;

/**
 * What a money request is for. {@link #walletReason()} is the {@code reason} sent to the wallet. Purchase
 * and checks are debits; {@link #SALE} is a credit (ADR 0020).
 */
public enum RequestPurpose {
    PURCHASE("aircraft.purchase"),
    CHECK_A("aircraft.check_a"),
    CHECK_D("aircraft.check_d"),
    /** The money of a sale: a credit, settled when it is recorded (ADR 0020). */
    SALE("aircraft.sale");

    /** Reason of a compensating credit for a late payment. */
    public static final String REFUND_REASON = "aircraft.refund";

    private final String walletReason;

    RequestPurpose(String walletReason) {
        this.walletReason = walletReason;
    }

    public String walletReason() {
        return walletReason;
    }

    public static RequestPurpose of(CheckType check) {
        return check == CheckType.A ? CHECK_A : CHECK_D;
    }

    /** The check this pays for, or {@code null} for a purchase or a sale. */
    public CheckType check() {
        return switch (this) {
            case PURCHASE, SALE -> null;
            case CHECK_A -> CheckType.A;
            case CHECK_D -> CheckType.D;
        };
    }
}
