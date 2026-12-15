package com.airlinemanager.cargo.adapter.out.messaging;

/** Payload of {@code wallet.CreditRequested} and {@code wallet.DebitRequested} v1, the Wallet context's contract. */
record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount, String reason) {
}
