package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.WalletAnswer;

import java.util.UUID;

/** A wallet answer ({@code WalletDebited}, {@code WalletDebitRejected}, {@code WalletCredited}) to correlate. */
public record WalletAnswerCommand(UUID eventId, WalletAnswer kind, UUID requestId, PlayerId playerId) {
}
