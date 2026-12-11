package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;

import java.util.Objects;
import java.util.UUID;

/**
 * Built from a {@code wallet.DebitRequested} command message.
 *
 * @param eventId   id of the message, used to drop duplicate deliveries (inbox)
 * @param requestId the asker's id for this debit; answered once, echoed in the answer
 * @param amount    currency and positive amount
 */
public record DebitWalletCommand(UUID eventId, RequestId requestId, PlayerId playerId, Money amount, Reason reason) {

    public DebitWalletCommand {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(reason, "reason");
    }
}
