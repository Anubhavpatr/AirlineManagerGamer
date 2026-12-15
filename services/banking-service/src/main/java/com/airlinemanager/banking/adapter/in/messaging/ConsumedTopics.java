package com.airlinemanager.banking.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it listens to. Our own copy:
 * services never import each other's classes.
 */
public final class ConsumedTopics {

    public static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    public static final String WALLET_CREDITED = "wallet.WalletCredited";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";
    public static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

    public static final String RESEARCH_EVENTS = "research.research.events.v1";
    public static final String RESEARCH_COMPLETED = "research.ResearchCompleted";

    public static final String WORLD_EVENTS = "world.world.events.v1";
    public static final String GAME_WORLD_STARTED = "world.GameWorldStarted";

    /** Round 12 (ADR 0042): structural profits of settled days, keyed by player id. */
    public static final String OPERATIONS_RESULT_EVENTS = "operations.result.events.v1";
    public static final String DAILY_RESULT_SETTLED = "operations.DailyResultSettled";
    public static final String DAILY_RESULT_UNPAID = "operations.DailyResultUnpaid";

    private ConsumedTopics() {
    }
}
