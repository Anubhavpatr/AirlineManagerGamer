package com.airlinemanager.banking.adapter.out.messaging;

/** Topics this service writes to through its outbox. */
public final class BankingTopics {

    /** Loan events ({@code LoanDisbursed}, …), keyed by player id. */
    public static final String LOAN_EVENTS = "banking.loan.events.v1";

    /** The Wallet context's command topic (owned by wallet-service, ADR 0006), keyed by player id. */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private BankingTopics() {
    }
}
