package com.airlinemanager.network.adapter.in.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Our reading of the {@code wallet.WalletDebited} v1 and {@code wallet.WalletDebitRejected} v1
 * payloads: only what correlates the answer. {@code rejectionCode}: rejections only.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WalletAnswerV1(String playerId, String requestId, String rejectionCode) {
}
