package com.airlinemanager.wallet.domain.event;

import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.RequestKind;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** {@code amount} was taken from a wallet for request {@code requestId}. */
public record WalletDebited(UUID eventId, Instant occurredAt, PlayerId playerId, RequestId requestId,
                            Money amount, Reason reason, Map<Currency, Money> balances)
        implements WalletRequestEvent {

    public WalletDebited {
        balances = WalletRequestEvent.copyBalances(balances);
    }

    /** The balance of the debited currency after the debit. */
    public Money newBalance() {
        return balances.get(amount.currency());
    }

    @Override
    public RequestKind requestKind() {
        return RequestKind.DEBIT;
    }

    @Override
    public WalletDebited replay() {
        return new WalletDebited(WalletRequestEvent.newEventId(), occurredAt, playerId, requestId, amount, reason, balances);
    }
}
