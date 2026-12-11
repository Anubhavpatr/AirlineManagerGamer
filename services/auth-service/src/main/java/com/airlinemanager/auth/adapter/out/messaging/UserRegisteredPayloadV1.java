package com.airlinemanager.auth.adapter.out.messaging;

/**
 * Published-language payload of {@code identity.UserRegistered} version 1 on
 * {@code identity.user.events.v1}. Additive changes only; anything else needs a new version
 * (ARCHITECTURE.md section 7).
 */
public record UserRegisteredPayloadV1(String userId, String username, String email) {
}
