package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.banking.domain.model.WalletAnswer;

import java.util.UUID;

/** A wallet answer: {@code WalletCredited}, {@code WalletDebited} or {@code WalletDebitRejected} v1. */
public record WalletAnswerCommand(UUID eventId, WalletAnswer kind, RequestId requestId, PlayerId playerId) {
}
