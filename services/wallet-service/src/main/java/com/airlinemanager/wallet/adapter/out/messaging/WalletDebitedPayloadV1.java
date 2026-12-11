package com.airlinemanager.wallet.adapter.out.messaging;

import java.util.Map;

/**
 * Payload of {@code wallet.WalletDebited} v1 on {@code wallet.wallet.events.v1}: {@code amount}
 * of {@code currency} was taken for {@code requestId}. {@code balances}: every currency's balance
 * after the debit, same shape as {@code WalletOpened}.
 */
public record WalletDebitedPayloadV1(String playerId, String requestId, String currency, long amount,
                                     String reason, Map<String, Long> balances) {
}
