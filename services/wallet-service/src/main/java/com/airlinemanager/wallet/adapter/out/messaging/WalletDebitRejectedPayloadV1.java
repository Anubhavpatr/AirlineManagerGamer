package com.airlinemanager.wallet.adapter.out.messaging;

import java.util.Map;

/**
 * Payload of {@code wallet.WalletDebitRejected} v1 on {@code wallet.wallet.events.v1}: the debit
 * for {@code requestId} was refused and nothing changed. {@code rejectionCode}: why
 * ({@code wallet.insufficient_funds}). {@code balances}: every currency's (unchanged) balance.
 */
public record WalletDebitRejectedPayloadV1(String playerId, String requestId, String currency, long amount,
                                           String reason, Map<String, Long> balances, String rejectionCode) {
}
