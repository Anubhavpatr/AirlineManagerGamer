package com.airlinemanager.network.adapter.out.messaging;

/**
 * Our copy of the Wallet context's {@code MoneyRequestV1}, the payload of {@code wallet.DebitRequested}
 * v1 and {@code wallet.CreditRequested} v1 on {@code wallet.wallet.commands.v1} (ADR 0006).
 * {@code amount}: whole units; {@code reason}: debits {@code route.open}, {@code hub.purchase},
 * {@code route.audit}; refunds {@code route.refund}, {@code hub.refund}, {@code audit.refund} (ADR 0015).
 */
public record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount,
                                    String reason) {
}
