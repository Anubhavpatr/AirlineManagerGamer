package com.airlinemanager.staff.adapter.out.messaging;

/** Topics this service writes. */
public final class StaffTopics {

    /** Owned: {@code staff.WorkforceChanged} and (round 12) {@code staff.TrainingPointsChanged}, key {@code playerId}. */
    public static final String WORKFORCE_EVENTS = "staff.workforce.events.v1";
    /** The Wallet context's command topic (its published language, ADR 0006). */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private StaffTopics() {
    }
}
