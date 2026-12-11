package com.airlinemanager.wallet.adapter.in.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Payload of {@code wallet.CreditRequested} v1 and {@code wallet.DebitRequested} v1 on
 * {@code wallet.wallet.commands.v1}. {@code currency}: {@code CASH}, {@code CREDITS},
 * {@code PRESTIGE} or {@code RESEARCH_POINTS}; {@code amount}: whole units, positive;
 * {@code reason}: lowercase dotted code such as {@code route.open}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record MoneyRequestV1(String requestId, String playerId, String currency, Long amount, String reason) {
}
