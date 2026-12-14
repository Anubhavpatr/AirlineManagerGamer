package com.airlinemanager.operations;

import com.airlinemanager.operations.application.port.in.ChangeServiceSettingUseCase;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 11 (brief S-b to S-d, ADR 0038) against real Postgres and Kafka: the services API end to end, the e2e
 * sequence of the brief (twelve at 0, LOUNGES +1, a second change the same day, +2 locked), research-service's real
 * {@code SERVICE_UNLOCK} payload replicated once and unlocking +2, and two concurrent first changes of one service
 * (advisory xact lock: exactly one row).
 */
class ServicesIntegrationTest extends OperationsIntegrationTestSupport {

    @Autowired ChangeServiceSettingUseCase changeSetting;

    /** Exactly as research-service publishes it (its ResearchMessagePactProviderTest), plus an unknown ref. */
    void serviceUnlock(String player, String eventId, String ref) {
        send(RESEARCH_EVENTS, player, envelopeWithId(eventId, player, """
                {"playerId":"%s","researchId":"SRV-LOUNGES-PREMIUM","track":"SERVICES","level":1,\
                "completedAt":"%s","effects":[{"kind":"SERVICE_UNLOCK","ref":"%s","value":null},\
                {"kind":"SERVICE_UNLOCK","ref":"CARGO_HOLD:PREMIUM","value":null}]}"""
                .formatted(player, Instant.now(), ref)));
    }

    static String envelopeWithId(String eventId, String player, String payload) {
        String envelope = envelope("research.ResearchCompleted", "PlayerResearch", player, Instant.now(), payload);
        return envelope.replaceFirst("\"eventId\":\"[0-9a-f-]+\"", "\"eventId\":\"" + eventId + "\"");
    }

    @Test
    void theBriefsSequence() {
        String player = UUID.randomUUID().toString();
        JsonNode services = get(player, "/api/operations/services").getBody();
        assertThat(services.get("services")).hasSize(12);
        services.get("services").forEach(s -> assertThat(s.get("setting").asInt()).isZero());
        assertThat(services.get("costPerPassenger").asLong()).isZero();

        ResponseEntity<JsonNode> changed = put(player, "/api/operations/services/LOUNGES", Map.of("setting", 1));
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(changed.getBody().get("services").get(1).get("nextSetting").asInt()).isEqualTo(1);
        assertThat(changed.getBody().get("services").get(1).get("changeableAt").isNull()).isFalse();

        ResponseEntity<JsonNode> again = put(player, "/api/operations/services/LOUNGES", Map.of("setting", 0));
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().get("code").asText()).isEqualTo("operations.service_change_cooldown");
        assertThat(again.getBody().get("changeableAt").isNull()).isFalse();

        ResponseEntity<JsonNode> locked = put(player, "/api/operations/services/LOUNGES", Map.of("setting", 2));
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(locked.getBody().get("code").asText()).isEqualTo("operations.setting_locked");

        assertThat(put(player, "/api/operations/services/NOPE", Map.of("setting", 1)).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(put(player, "/api/operations/services/DESKS", Map.of("setting", 5)).getBody().get("code").asText())
                .isEqualTo("operations.invalid_setting");
        assertThat(get(player, "/api/operations/services/catalogue").getBody()).hasSize(12);
        assertThat(get(player, "/api/operations/characteristics").getBody().get("services").get("COMFORT").asInt())
                .as("LOUNGES +1 applies from tomorrow").isZero();
    }

    @Test
    void aServiceUnlockIsReplicatedOnceAndOpensPlusTwo() throws Exception {
        String player = UUID.randomUUID().toString();
        String eventId = UUID.randomUUID().toString();
        serviceUnlock(player, eventId, "LOUNGES:PREMIUM");
        serviceUnlock(player, eventId, "LOUNGES:PREMIUM"); // redelivery
        await("the unlock of " + player, () -> count("SELECT count(*) FROM operations.service_unlock WHERE player_id = ?1",
                UUID.fromString(player)) == 1);
        Thread.sleep(1000);
        assertThat(count("SELECT count(*) FROM operations.service_unlock WHERE player_id = ?1", UUID.fromString(player)))
                .as("unknown service ignored, redelivery ignored").isEqualTo(1);

        JsonNode lounges = get(player, "/api/operations/services").getBody().get("services").get(1);
        assertThat(lounges.get("premiumUnlocked").asBoolean()).isTrue();
        assertThat(lounges.get("budgetUnlocked").asBoolean()).isFalse();
        ResponseEntity<JsonNode> premium = put(player, "/api/operations/services/LOUNGES", Map.of("setting", 2));
        assertThat(premium.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(premium.getBody().get("services").get(1).get("nextSetting").asInt()).isEqualTo(2);
    }

    @Test
    void twoConcurrentFirstChangesOfOneServiceWriteOneRow() throws Exception {
        PlayerId player = PlayerId.of(UUID.randomUUID().toString());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int setting : new int[] {1, -1}) {
            Callable<Boolean> change = () -> {
                start.await();
                try {
                    changeSetting.changeSetting(player, ServiceId.DESKS, setting);
                    return true;
                } catch (ServiceChangeCooldownException e) {
                    return false;
                }
            };
            results.add(pool.submit(change));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> r : results) {
            succeeded += r.get() ? 1 : 0;
        }
        pool.shutdown();
        assertThat(succeeded).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM operations.service_setting_history WHERE player_id = ?1",
                player.value())).isEqualTo(1);
    }
}
