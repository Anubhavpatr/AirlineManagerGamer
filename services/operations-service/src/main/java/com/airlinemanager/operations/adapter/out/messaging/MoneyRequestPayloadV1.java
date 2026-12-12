package com.airlinemanager.operations.adapter.out.messaging;

/**
 * Our copy of the Wallet context's {@code MoneyRequestV1}: {@code wallet.DebitRequested} v1 and
 * {@code wallet.CreditRequested} v1 (ADR 0006). Reasons: {@code flight.revenue}, {@code flight.loss},
 * {@code route.study}, {@code study.refund}.
 */
public record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount, String reason) {
}
