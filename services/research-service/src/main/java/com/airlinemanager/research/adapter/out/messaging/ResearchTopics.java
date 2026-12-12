package com.airlinemanager.research.adapter.out.messaging;

/** Topics this service writes to through its outbox. */
public final class ResearchTopics {

    /** Research events ({@code ResearchStarted}, {@code ResearchCompleted}), keyed by player id. */
    public static final String RESEARCH_EVENTS = "research.research.events.v1";

    /** The Wallet context's command topic (owned by wallet-service, ADR 0006), keyed by player id. */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private ResearchTopics() {
    }
}
