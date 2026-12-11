package com.airlinemanager.wallet.adapter.out.messaging;

import java.util.Map;

/**
 * Payload of {@code wallet.WalletCredited} v1 on {@code wallet.wallet.events.v1}: {@code amount}
 * of {@code currency} was added for {@code requestId}. {@code balances}: every currency's balance
 * after the credit, same shape as {@code WalletOpened}.
 */
public record WalletCreditedPayloadV1(String playerId, String requestId, String currency, long amount,
                                      String reason, Map<String, Long> balances) {
}
