package com.airlinemanager.fleet.domain.model;

/** What a money request pays for. {@link #walletReason()} is the {@code reason} sent to the wallet. */
public enum RequestPurpose {
    PURCHASE("aircraft.purchase"),
    CHECK_A("aircraft.check_a"),
    CHECK_D("aircraft.check_d");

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

    /** The check this pays for, or {@code null} for a purchase. */
    public CheckType check() {
        return switch (this) {
            case PURCHASE -> null;
            case CHECK_A -> CheckType.A;
            case CHECK_D -> CheckType.D;
        };
    }
}
