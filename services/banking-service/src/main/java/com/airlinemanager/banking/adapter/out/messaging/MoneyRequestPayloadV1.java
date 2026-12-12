package com.airlinemanager.banking.adapter.out.messaging;

/**
 * Our copy of the Wallet context's {@code MoneyRequestV1}: {@code wallet.DebitRequested} v1 and
 * {@code wallet.CreditRequested} v1 (ADR 0006). Reasons: {@code loan.disbursement}, {@code loan.installment},
 * {@code loan.repayment}, {@code loan.refund}.
 */
public record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount, String reason) {
}
