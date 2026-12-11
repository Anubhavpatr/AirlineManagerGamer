package com.airlinemanager.wallet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.RequestKind;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * The answer to one credit or debit request. Every answer carries the request id, the amount asked
 * for and the wallet's balances right after the request was handled (all currencies), so a
 * projection can replace its copy instead of adding up amounts.
 *
 * <p>Answers are kept per request id: asking again with the same request id gets {@link #replay()},
 * the same answer under a new event id.
 */
public sealed interface WalletRequestEvent extends DomainEvent
        permits WalletCredited, WalletDebited, WalletDebitRejected {

    String REQUEST_ID_REUSED = "wallet.request_id_reused";

    PlayerId playerId();

    RequestId requestId();

    Money amount();

    Reason reason();

    /** Every currency's balance after the request (unchanged for a rejection). */
    Map<Currency, Money> balances();

    RequestKind requestKind();

    /** The same answer (same facts and {@code occurredAt}) under a new event id. */
    WalletRequestEvent replay();

    /**
     * A request id names one request. Reusing it for another player, kind or amount is a bug of
     * the asker, not a repeat.
     *
     * @throws InvariantViolationException {@value #REQUEST_ID_REUSED} if the request differs
     */
    default void requireSameRequest(RequestKind kind, PlayerId playerId, Money amount) {
        if (kind != requestKind() || !playerId.equals(playerId()) || !amount.equals(amount())) {
            throw new InvariantViolationException(REQUEST_ID_REUSED, "Request " + requestId()
                    + " was already used for a " + requestKind() + " of " + amount().amount() + " "
                    + amount().currency() + " for player " + playerId());
        }
    }

    /** Immutable copy in {@link Currency} order; every currency must be present. */
    static Map<Currency, Money> copyBalances(Map<Currency, Money> balances) {
        Map<Currency, Money> copy = new EnumMap<>(Currency.class);
        copy.putAll(balances);
        for (Currency currency : Currency.values()) {
            if (!copy.containsKey(currency)) {
                throw new InvariantViolationException("wallet.invalid_event", "Balance of " + currency + " is missing");
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    static UUID newEventId() {
        return UUID.randomUUID();
    }
}
