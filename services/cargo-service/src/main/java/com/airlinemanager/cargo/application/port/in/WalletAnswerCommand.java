package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.WalletAnswer;

import java.util.UUID;

/** The wallet's answer to the money request {@code requestId}, cargo's or anybody's. */
public record WalletAnswerCommand(UUID eventId, WalletAnswer kind, UUID requestId, PlayerId playerId) {
}
