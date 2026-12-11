package com.airlinemanager.wallet.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletOpened;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * All balances of one player. Same id as the player. Invariant: every currency has a balance and
 * no balance is ever negative (no overdraft). Credits and debits answer a request ({@link RequestId});
 * remembering which requests were already answered is the application's job (ADR 0006).
 */
public final class Wallet extends AggregateRoot<PlayerId> {

    private static final String INVALID = "wallet.invalid_wallet";

    private final PlayerId playerId;
    private final EnumMap<Currency, Money> balances;
    private final Instant openedAt;
    private Instant updatedAt;

    private Wallet(PlayerId playerId, Map<Currency, Money> balances, Instant openedAt, Instant updatedAt) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        // Same rule as starting balances: every currency present, in its own currency.
        this.balances = new EnumMap<>(new StartingBalances(balances).balances());
        this.openedAt = Preconditions.requireNonNull(openedAt, INVALID, "openedAt is required");
        this.updatedAt = Preconditions.requireNonNull(updatedAt, INVALID, "updatedAt is required");
    }

    /** Opens the wallet of a new player with the starting balances and records {@link WalletOpened}. */
    public static Wallet open(PlayerId playerId, StartingBalances startingBalances, Instant now) {
        Wallet wallet = new Wallet(playerId, startingBalances.balances(), now, now);
        wallet.registerEvent(new WalletOpened(UUID.randomUUID(), now, playerId, wallet.balances()));
        return wallet;
    }

    /** Rehydrates from persistence. Records no events. */
    public static Wallet restore(PlayerId playerId, Map<Currency, Money> balances, Instant openedAt, Instant updatedAt) {
        return new Wallet(playerId, balances, openedAt, updatedAt);
    }

    /**
     * Adds a positive amount for {@code requestId} and records {@link WalletCredited}.
     *
     * @throws com.airlinemanager.domaincore.InvariantViolationException {@code wallet.balance_overflow}
     *         if the balance would exceed {@code Long.MAX_VALUE}; nothing changes
     */
    public void credit(RequestId requestId, Money amount, Reason reason, Instant now) {
        requireRequest(requestId, amount, reason);
        Money newBalance = balance(amount.currency()).plus(amount);
        balances.put(amount.currency(), newBalance);
        updatedAt = now;
        registerEvent(new WalletCredited(UUID.randomUUID(), now, playerId, requestId, amount, reason, balances()));
    }

    /**
     * Takes a positive amount for {@code requestId} and records {@link WalletDebited}. If the balance
     * is lower than {@code amount}, nothing changes and {@link WalletDebitRejected} is recorded
     * instead: a wallet never goes negative, and a refused debit is an outcome, not an error.
     */
    public DebitOutcome debit(RequestId requestId, Money amount, Reason reason, Instant now) {
        requireRequest(requestId, amount, reason);
        Money balance = balance(amount.currency());
        if (balance.isLessThan(amount)) {
            registerEvent(new WalletDebitRejected(UUID.randomUUID(), now, playerId, requestId, amount, reason,
                    balances(), WalletDebitRejected.INSUFFICIENT_FUNDS));
            return DebitOutcome.REJECTED;
        }
        balances.put(amount.currency(), balance.minus(amount));
        updatedAt = now;
        registerEvent(new WalletDebited(UUID.randomUUID(), now, playerId, requestId, amount, reason, balances()));
        return DebitOutcome.DEBITED;
    }

    private static void requireRequest(RequestId requestId, Money amount, Reason reason) {
        Preconditions.requireNonNull(requestId, RequestId.INVALID, "Request id is required");
        Preconditions.requireNonNull(reason, Reason.INVALID, "Reason is required");
        requirePositive(amount);
    }

    private static void requirePositive(Money amount) {
        Preconditions.requireNonNull(amount, Money.INVALID_AMOUNT, "Amount is required");
        Preconditions.require(!amount.isZero(), Money.INVALID_AMOUNT, "Amount must be positive");
    }

    @Override
    public PlayerId id() { return playerId; }

    public Money balance(Currency currency) { return balances.get(currency); }

    /** Every currency's balance, in {@link Currency} order. */
    public Map<Currency, Money> balances() { return Collections.unmodifiableMap(new EnumMap<>(balances)); }

    public Instant openedAt() { return openedAt; }
    public Instant updatedAt() { return updatedAt; }
}
