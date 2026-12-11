package com.airlinemanager.outbox;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxRelayTest {

    @Test
    void advisoryLockKeyIsStablePerServiceAndDiffersBetweenServices() {
        assertThat(OutboxRelay.advisoryLockKey("auth-service"))
                .isEqualTo(OutboxRelay.advisoryLockKey("auth-service"))
                .isNotEqualTo(OutboxRelay.advisoryLockKey("player-service"));
    }
}
