package com.airlinemanager.operations.adapter.out.messaging;

/** Topics this service writes to through its outbox. */
public final class OperationsTopics {

    /** Route market events ({@code FaresChanged}), keyed by player id. */
    public static final String MARKET_EVENTS = "operations.market.events.v1";

    /** Daily result events ({@code DailyResultSettled}, {@code DailyResultUnpaid}), keyed by player id. */
    public static final String RESULT_EVENTS = "operations.result.events.v1";

    /** The Wallet context's command topic (owned by wallet-service, ADR 0006), keyed by player id. */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private OperationsTopics() {
    }
}
