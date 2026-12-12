package com.airlinemanager.operations;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The study fee saga against the fake wallet, the payment timeout and the World ACL. */
class StudiesIntegrationTest extends OperationsIntegrationTestSupport {

    private String openRoute(String player) throws InterruptedException {
        String route = UUID.randomUUID().toString();
        routeOpened(player, route, 1000, 10, 10);
        awaitBody(player, "/api/operations/routes/" + route, "the market", m -> true);
        return route;
    }

    @Test
    void aPaidSimulationCompletesWithItsEstimate() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = openRoute(player);

        ResponseEntity<JsonNode> accepted = post(player, "/api/operations/routes/" + route + "/simulations",
                Map.of("economy", 120, "business", 338, "first", 585));

        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(accepted.getBody().get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(accepted.getBody().get("cost").asLong()).isEqualTo(5000);
        String study = accepted.getBody().get("studyId").asText();
        JsonNode done = awaitBody(player, "/api/operations/studies/" + study, "the study to complete",
                s -> "COMPLETED".equals(s.get("status").asText()));
        assertThat(done.get("result").get("fares").get("economy").asLong()).isEqualTo(120);
        assertThat(done.get("ageGameDays").asLong()).isZero();
        JsonNode fee = WALLET.awaitCommands(player, 1).get(0);
        assertThat(fee.get("payload").get("reason").asText()).isEqualTo("route.study");
        assertThat(get(UUID.randomUUID().toString(), "/api/operations/studies/" + study).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anUnpaidStudyTimesOutAndALatePaymentIsRefunded() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = openRoute(player);
        WALLET.silence(player);
        String study = post(player, "/api/operations/routes/" + route + "/simulations",
                Map.of("economy", 120, "business", 338, "first", 585)).getBody().get("studyId").asText();
        JsonNode fee = WALLET.awaitCommands(player, 1).get(0);

        clock.advance(Duration.ofMinutes(11));
        studyTimeoutJob.run();
        clock.reset();

        JsonNode cancelled = get(player, "/api/operations/studies/" + study).getBody();
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("result").isNull()).isTrue();

        WALLET.answer(player, "wallet.WalletDebited", fee.get("payload").get("requestId").asText(), 5000, null);

        List<JsonNode> commands = WALLET.awaitCommands(player, 2);
        assertThat(commands.get(1).get("eventType").asText()).isEqualTo("wallet.CreditRequested");
        assertThat(commands.get(1).get("payload").get("reason").asText()).isEqualTo("study.refund");
        assertThat(commands.get(1).get("payload").get("amount").asLong()).isEqualTo(5000);
    }

    @Test
    void anAuditReadsWorldAndChargesPerStarOfTheDestination() throws Exception {
        String player = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> accepted = post(player, "/api/operations/audits", Map.of("from", "dxb", "to", "LHR"));

        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(accepted.getBody().get("cost").asLong()).isEqualTo(50_000);
        JsonNode done = awaitBody(player, "/api/operations/studies/" + accepted.getBody().get("studyId").asText(),
                "the audit to complete", s -> "COMPLETED".equals(s.get("status").asText()));
        assertThat(done.get("kind").asText()).isEqualTo("AUDIT");
        assertThat(done.get("result").get("distanceKm").asLong()).isBetween(5400L, 5550L);
        assertThat(done.get("result").get("classes").get("economy").get("idealFare").asLong()).isPositive();

        ResponseEntity<JsonNode> unknown = post(player, "/api/operations/audits", Map.of("from", "DXB", "to", "XXX"));
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknown.getBody().get("code").asText()).isEqualTo("operations.airport_not_found");
    }
}
