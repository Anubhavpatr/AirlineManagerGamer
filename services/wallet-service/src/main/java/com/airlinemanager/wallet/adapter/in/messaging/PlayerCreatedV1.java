package com.airlinemanager.wallet.adapter.in.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Our reading of the {@code player.PlayerCreated} v1 payload: only the id matters here. */
@JsonIgnoreProperties(ignoreUnknown = true)
record PlayerCreatedV1(String playerId) {
}
