package com.airlinemanager.player.adapter.in.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Our reading of the {@code identity.UserRegistered} v1 payload. Unknown fields are ignored. */
@JsonIgnoreProperties(ignoreUnknown = true)
record UserRegisteredV1(String userId, String username) {
}
