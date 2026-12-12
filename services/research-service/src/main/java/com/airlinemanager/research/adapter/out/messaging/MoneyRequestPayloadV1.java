package com.airlinemanager.research.adapter.out.messaging;

/**
 * Our copy of the Wallet context's {@code MoneyRequestV1}: {@code wallet.DebitRequested} v1 and
 * {@code wallet.CreditRequested} v1 (ADR 0006). Reasons: {@code research.budget}, {@code research.purchase},
 * {@code research.refund}, {@code lab.convert}.
 */
public record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount, String reason) {
}
