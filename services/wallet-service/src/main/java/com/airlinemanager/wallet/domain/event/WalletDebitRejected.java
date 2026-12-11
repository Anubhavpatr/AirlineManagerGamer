package com.airlinemanager.wallet.domain.event;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.wallet.domain.exception.InsufficientFundsException;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.RequestKind;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A debit for request {@code requestId} was refused and nothing changed. An outcome the asker
 * reacts to (e.g. cancel the route), not an error.
 *
 * @param rejectionCode why: {@value #INSUFFICIENT_FUNDS}
 * @param balances      the unchanged balances
 */
public record WalletDebitRejected(UUID eventId, Instant occurredAt, PlayerId playerId, RequestId requestId,
                                  Money amount, Reason reason, Map<Currency, Money> balances,
                                  String rejectionCode)
        implements WalletRequestEvent {

    /** The balance was lower than the amount. Same code as {@link InsufficientFundsException}. */
    public static final String INSUFFICIENT_FUNDS = InsufficientFundsException.CODE;

    public WalletDebitRejected {
        balances = WalletRequestEvent.copyBalances(balances);
        Preconditions.requireNonBlank(rejectionCode, "wallet.invalid_event", "rejectionCode is required");
    }

    @Override
    public RequestKind requestKind() {
        return RequestKind.DEBIT;
    }

    @Override
    public WalletDebitRejected replay() {
        return new WalletDebitRejected(WalletRequestEvent.newEventId(), occurredAt, playerId, requestId, amount, reason,
                balances, rejectionCode);
    }
}
