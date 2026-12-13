package com.airlinemanager.operations;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 8 (brief section C.2, ADR 0028): research-service's real {@code ResearchCompleted} payloads set the
 * player's study discounts, the next audit and simulation are debited at the discounted fee, the response shows
 * {@code baseCost} and {@code discountPercent}, and a late payment is refunded at the discounted fee.
 */
class StudyDiscountsIntegrationTest extends OperationsIntegrationTestSupport {

    /** Exactly as research-service publishes it (its OutboxDomainEventPublisherTest), plus an unknown kind. */
    void researchCompleted(String player, String researchId, String kind, long total, Instant completedAt) {
        send(RESEARCH_EVENTS, player, envelope("research.ResearchCompleted", "PlayerResearch", player, Instant.now(), """
                {"playerId":"%s","researchId":"%s","track":"GENERAL","level":2,"completedAt":"%s",\
                "effects":[{"kind":"%s","ref":null,"value":%d},null,{"kind":"NEW_KIND","ref":"x","value":1}]}"""
                .formatted(player, researchId, completedAt, kind, total)));
    }

    void awaitDiscounts(String player, int audit, int simulation) throws InterruptedException {
        await("discounts " + audit + " / " + simulation + " for " + player, () -> count(
                "SELECT count(*) FROM operations.player_study_discount WHERE player_id = ?1 AND audit_percent = ?2"
                        + " AND simulation_percent = ?3", UUID.fromString(player), audit, simulation) == 1);
    }

    @Test
    void anAuditIsChargedAtTheDiscountedFee() throws Exception {
        String player = UUID.randomUUID().toString();
        Instant t = Instant.now();
        researchCompleted(player, "GEN-TEAM-2", "AUDIT_DISCOUNT_PERCENT", 20, t);
        awaitDiscounts(player, 20, 0);

        ResponseEntity<JsonNode> accepted = post(player, "/api/operations/audits", Map.of("from", "DXB", "to", "LHR"));
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(accepted.getBody().get("cost").asLong()).isEqualTo(40_000);
        assertThat(accepted.getBody().get("baseCost").asLong()).isEqualTo(50_000);
        assertThat(accepted.getBody().get("discountPercent").asInt()).isEqualTo(20);
        JsonNode fee = WALLET.awaitCommands(player, 1).get(0).get("payload");
        assertThat(fee.get("amount").asLong()).isEqualTo(40_000);

        JsonNode study = get(player, "/api/operations/studies/" + accepted.getBody().get("studyId").asText()).getBody();
        assertThat(study.get("cost").asLong()).isEqualTo(40_000);
        assertThat(study.get("baseCost").asLong()).isEqualTo(50_000);
        assertThat(study.get("discountPercent").asInt()).isEqualTo(20);

        // An older, smaller total arriving late never lowers the discount.
        researchCompleted(player, "GEN-TEAM-1", "AUDIT_DISCOUNT_PERCENT", 10, t.minusSeconds(600));
        Thread.sleep(1000);
        awaitDiscounts(player, 20, 0);
    }

    @Test
    void aLateSimulationPaymentIsRefundedAtTheDiscountedFee() throws Exception {
        String player = UUID.randomUUID().toString();
        researchCompleted(player, "GEN-OFFICE-3", "SIMULATION_DISCOUNT_PERCENT", 45, Instant.now());
        awaitDiscounts(player, 0, 45);
        String route = UUID.randomUUID().toString();
        routeOpened(player, route, 1000, 10, 10);
        awaitBody(player, "/api/operations/routes/" + route, "the market", m -> true);

        WALLET.silence(player);
        ResponseEntity<JsonNode> accepted = post(player, "/api/operations/routes/" + route + "/simulations",
                Map.of("economy", 120, "business", 338, "first", 585));
        assertThat(accepted.getBody().get("cost").asLong()).isEqualTo(2_750);
        assertThat(accepted.getBody().get("baseCost").asLong()).isEqualTo(5_000);
        JsonNode fee = WALLET.awaitCommands(player, 1).get(0);
        assertThat(fee.get("payload").get("amount").asLong()).isEqualTo(2_750);

        clock.advance(Duration.ofMinutes(11));
        studyTimeoutJob.run();
        clock.reset();
        WALLET.answer(player, "wallet.WalletDebited", fee.get("payload").get("requestId").asText(), 2_750, null);

        List<JsonNode> commands = WALLET.awaitCommands(player, 2);
        assertThat(commands.get(1).get("payload").get("reason").asText()).isEqualTo("study.refund");
        assertThat(commands.get(1).get("payload").get("amount").asLong()).isEqualTo(2_750);
    }

    @Test
    void anotherPlayerPaysTheFullFee() throws Exception {
        String player = UUID.randomUUID().toString();
        researchCompleted(player, "GEN-TEAM-4", "AUDIT_DISCOUNT_PERCENT", 40, Instant.now());
        awaitDiscounts(player, 40, 0);
        ResponseEntity<JsonNode> other = post(UUID.randomUUID().toString(), "/api/operations/audits",
                Map.of("from", "DXB", "to", "LHR"));
        assertThat(other.getBody().get("cost").asLong()).isEqualTo(50_000);
        assertThat(other.getBody().get("discountPercent").asInt()).isZero();
    }
}
