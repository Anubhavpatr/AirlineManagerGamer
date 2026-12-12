package com.airlinemanager.fleet.adapter.out.messaging;

/**
 * Our copy of the Wallet context's {@code MoneyRequestV1}, the payload of {@code wallet.DebitRequested}
 * v1 and {@code wallet.CreditRequested} v1 on {@code wallet.wallet.commands.v1} (ADR 0006).
 * {@code amount}: whole units; {@code reason}: {@code aircraft.purchase}, {@code aircraft.check_a},
 * {@code aircraft.check_d}, {@code aircraft.refund} or {@code aircraft.sale} (ADR 0020).
 */
public record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount, String reason) {
}
