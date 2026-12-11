package com.airlinemanager.wallet.adapter.out.messaging;

import java.util.Map;

/**
 * Payload of {@code wallet.WalletOpened} v1 on {@code wallet.wallet.events.v1}.
 * {@code balances}: currency name ({@code CASH}, {@code CREDITS}, {@code PRESTIGE},
 * {@code RESEARCH_POINTS}) → whole units. Every currency is present.
 */
public record WalletOpenedPayloadV1(String playerId, Map<String, Long> balances) {
}
