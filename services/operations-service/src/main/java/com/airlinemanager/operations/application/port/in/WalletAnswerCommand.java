package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;

import java.util.UUID;

/** A wallet answer: {@code WalletCredited}, {@code WalletDebited} or {@code WalletDebitRejected} v1. */
public record WalletAnswerCommand(UUID eventId, Kind kind, RequestId requestId, PlayerId playerId,
                                  String rejectionCode) {

    public enum Kind { CREDITED, DEBITED, DEBIT_REJECTED }
}
