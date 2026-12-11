package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;

import java.util.Objects;
import java.util.UUID;

/**
 * Built from {@code wallet.WalletDebited} or {@code wallet.WalletDebitRejected}.
 *
 * @param eventId       id of the message, used to drop duplicate deliveries (inbox)
 * @param requestId     the request the wallet answered; finds the route
 * @param rejectionCode only for {@link Kind#DEBIT_REJECTED}
 */
public record WalletAnswerCommand(UUID eventId, Kind kind, RequestId requestId, PlayerId playerId,
                                  CancelReason rejectionCode) {

    public enum Kind {
        DEBITED,
        DEBIT_REJECTED
    }

    public WalletAnswerCommand {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(playerId, "playerId");
        if ((kind == Kind.DEBIT_REJECTED) != (rejectionCode != null)) {
            throw new IllegalArgumentException("A rejection code is required exactly for DEBIT_REJECTED");
        }
    }

    public static WalletAnswerCommand debited(UUID eventId, RequestId requestId, PlayerId playerId) {
        return new WalletAnswerCommand(eventId, Kind.DEBITED, requestId, playerId, null);
    }

    public static WalletAnswerCommand rejected(UUID eventId, RequestId requestId, PlayerId playerId,
                                               CancelReason rejectionCode) {
        return new WalletAnswerCommand(eventId, Kind.DEBIT_REJECTED, requestId, playerId, rejectionCode);
    }
}
