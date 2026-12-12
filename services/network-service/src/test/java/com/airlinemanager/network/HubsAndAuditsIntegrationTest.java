package com.airlinemanager.network;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/** The hub purchase and audit sagas and the per-hub route discount against real Postgres and Kafka (ADR 0015). */
@Tag("integration")
class HubsAndAuditsIntegrationTest extends NetworkIntegrationTestSupport {

    /** (100,000 + 0.01 × 80,000,000) × (1 + 0.5 × 1). */
    static final long SECOND_HUB_AT_LHR = 1_350_000;
    /** 10,000 × 5 traffic stars. */
    static final long AUDIT_FEE = 50_000;

    // --- hubs ------------------------------------------------------------------------------------

    @Test
    void theFirstHubIsFreeAndTheSecondIsPaid() throws Exception {
        String player = UUID.randomUUID().toString();

        JsonNode freeQuote = get(player, "/api/network/hubs/quote?iata=DXB").getBody();
        assertThat(freeQuote.get("free").asBoolean()).isTrue();
        assertThat(freeQuote.get("price").asLong()).isZero();
        ResponseEntity<JsonNode> first = buyHub(player, "dxb");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(first.getBody().get("status").asText()).isEqualTo("ACTIVE");
        assertThat(first.getBody().get("price").asLong()).isZero();
        String dxb = first.getBody().get("hubId").asText();

        JsonNode quote = get(player, "/api/network/hubs/quote?iata=LHR").getBody();
        assertThat(quote.get("price").asLong()).isEqualTo(SECOND_HUB_AT_LHR);
        assertThat(quote.get("hubsOwned").asInt()).isEqualTo(1);
        ResponseEntity<JsonNode> second = buyHub(player, "LHR");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(second.getBody().get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(second.getBody().get("price").asLong()).isEqualTo(SECOND_HUB_AT_LHR);
        String lhr = second.getBody().get("hubId").asText();

        JsonNode active = awaitStatusAt(player, "/api/network/hubs/" + lhr, "ACTIVE");
        assertThat(active.get("iata").asText()).isEqualTo("LHR");
        assertThat(active.get("free").asBoolean()).isFalse();
        assertThat(active.get("runwayCategory").asInt()).isEqualTo(10);
        assertThat(active.get("annualPassengers").asLong()).isEqualTo(80_000_000);
        assertThat(active.get("activeAt").isNull()).isFalse();
        assertThat(WALLET.cash(player)).isEqualTo(STARTING_CASH - SECOND_HUB_AT_LHR);
        JsonNode debit = WALLET.commands(player).get(0);
        assertThat(debit.get("eventType").asText()).isEqualTo("wallet.DebitRequested");
        assertThat(debit.at("/payload/reason").asText()).isEqualTo("hub.purchase");
        assertThat(debit.at("/payload/amount").asLong()).isEqualTo(SECOND_HUB_AT_LHR);

        JsonNode hubs = get(player, "/api/network/hubs").getBody();
        assertThat(hubs).extracting(h -> h.get("hubId").asText()).containsExactly(dxb, lhr);

        List<JsonNode> events = events(HUB_TOPIC, player, 2);
        assertThat(events).extracting(e -> e.get("eventType").asText())
                .containsExactly("network.HubOpened", "network.HubOpened");
        assertThat(events).allSatisfy(e -> {
            assertThat(e.get("eventVersion").asInt()).isEqualTo(1);
            assertThat(e.get("aggregateType").asText()).isEqualTo("Hub");
            assertThat(e.get("aggregateId").asText()).isEqualTo(player);
            assertThat(e.at("/payload/playerId").asText()).isEqualTo(player);
        });
        JsonNode freeHub = events.get(0).get("payload");
        assertThat(freeHub.get("hubId").asText()).isEqualTo(dxb);
        assertThat(freeHub.get("iata").asText()).isEqualTo("DXB");
        assertThat(freeHub.get("latitude").asDouble()).isEqualTo(25.2528);
        assertThat(freeHub.get("free").asBoolean()).isTrue();
        assertThat(freeHub.get("price").asLong()).isZero();
        JsonNode paidHub = events.get(1).get("payload");
        assertThat(paidHub.get("hubId").asText()).isEqualTo(lhr);
        assertThat(paidHub.get("free").asBoolean()).isFalse();
        assertThat(paidHub.get("price").asLong()).isEqualTo(SECOND_HUB_AT_LHR);

        // A route may now start at the new hub, at a fresh 70 %.
        ResponseEntity<JsonNode> route = open(player, "LHR", "JFK");
        assertThat(route.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(route.getBody().get("discountPercent").asInt()).isEqualTo(70);
    }

    @Test
    void aRejectedPurchaseIsCancelledAndTheHubCannotBeUsed() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.setCash(player, 100);

        String lhr = buyHub(player, "LHR").getBody().get("hubId").asText();

        JsonNode cancelled = awaitStatusAt(player, "/api/network/hubs/" + lhr, "CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("wallet.insufficient_funds");
        assertThat(WALLET.cash(player)).isEqualTo(100);
        ResponseEntity<JsonNode> route = open(player, "LHR", "JFK");
        assertThat(route.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(route.getBody().get("code").asText()).isEqualTo("network.hub_required");

        List<JsonNode> events = events(HUB_TOPIC, player, 2);
        assertThat(events).extracting(e -> e.get("eventType").asText())
                .containsExactly("network.HubOpened", "network.HubPurchaseCancelled");
        JsonNode payload = events.get(1).get("payload");
        assertThat(payload.size()).isEqualTo(4);
        assertThat(payload.get("hubId").asText()).isEqualTo(lhr);
        assertThat(payload.get("iata").asText()).isEqualTo("LHR");
        assertThat(payload.get("reason").asText()).isEqualTo("wallet.insufficient_funds");

        // The airport is free to buy again.
        WALLET.setCash(player, STARTING_CASH);
        String again = buyHub(player, "LHR").getBody().get("hubId").asText();
        awaitStatusAt(player, "/api/network/hubs/" + again, "ACTIVE");
    }

    @Test
    void anUnpaidHubTimesOutAndALatePaymentIsRefundedOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.silence(player);
        String lhr = buyHub(player, "LHR").getBody().get("hubId").asText();
        JsonNode debit = WALLET.awaitCommands(player, 1).get(0);
        String requestId = debit.at("/payload/requestId").asText();

        runTimeoutJobAfter(Duration.ofMinutes(11));

        JsonNode cancelled = get(player, "/api/network/hubs/" + lhr).getBody();
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("network.payment_timeout");

        WALLET.answer(player, "wallet.WalletDebited", requestId, SECOND_HUB_AT_LHR, null);
        WALLET.answer(player, "wallet.WalletDebited", requestId, SECOND_HUB_AT_LHR, null);
        WALLET.awaitCommands(player, 2);
        Thread.sleep(2_000); // give a wrong second refund time to show up
        List<JsonNode> commands = WALLET.commands(player);
        assertThat(commands).extracting(c -> c.get("eventType").asText())
                .containsExactly("wallet.DebitRequested", "wallet.CreditRequested");
        JsonNode refund = commands.get(1).get("payload");
        assertThat(refund.get("reason").asText()).isEqualTo("hub.refund");
        assertThat(refund.get("amount").asLong()).isEqualTo(SECOND_HUB_AT_LHR);
        assertThat(refund.get("requestId").asText()).isNotEqualTo(requestId);

        List<JsonNode> events = events(HUB_TOPIC, player, 2);
        assertThat(events.get(1).get("eventType").asText()).isEqualTo("network.HubPurchaseCancelled");
        assertThat(events.get(1).at("/payload/reason").asText()).isEqualTo("network.payment_timeout");
    }

    @Test
    void oneHubPerAirportPerPlayerAndHubsArePrivate() {
        String player = UUID.randomUUID().toString();
        String dxb = freeHub(player, "DXB");

        ResponseEntity<JsonNode> twice = buyHub(player, "DXB");
        assertThat(twice.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(twice.getBody().get("code").asText()).isEqualTo("network.hub_exists");

        String stranger = UUID.randomUUID().toString();
        ResponseEntity<JsonNode> foreign = get(stranger, "/api/network/hubs/" + dxb);
        assertThat(foreign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreign.getBody().get("code").asText()).isEqualTo("network.hub_not_found");
        assertThat(get(stranger, "/api/network/hubs").getBody()).isEmpty();
        freeHub(stranger, "DXB"); // another player may hold the same airport
        ResponseEntity<JsonNode> unknown = buyHub(player, "XXX");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknown.getBody().get("code").asText()).isEqualTo("network.airport_not_found");
        assertThat(hubRows(player)).isEqualTo(1);
    }

    @Test
    void simultaneousPurchasesOfOneAirportCreateOneHub() throws Exception {
        String player = UUID.randomUUID().toString();
        List<Callable<HttpStatus>> requests = List.of(
                () -> HttpStatus.valueOf(buyHub(player, "DXB").getStatusCode().value()),
                () -> HttpStatus.valueOf(buyHub(player, "dxb").getStatusCode().value()),
                () -> HttpStatus.valueOf(buyHub(player, "DXB").getStatusCode().value()));

        List<HttpStatus> statuses = inParallel(requests);

        assertThat(statuses).filteredOn(s -> s == HttpStatus.ACCEPTED).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == HttpStatus.CONFLICT).hasSize(2);
        assertThat(hubRows(player)).isEqualTo(1);
    }

    // --- the discount ---------------------------------------------------------------------------------

    @Test
    void simultaneousRouteRequestsAtOneHubGetDifferentDiscounts() throws Exception {
        for (int round = 0; round < 3; round++) {
            String player = UUID.randomUUID().toString();
            freeHub(player, "DXB");
            WALLET.silence(player);
            List<Callable<Integer>> requests = List.of(
                    () -> open(player, "DXB", "LHR").getBody().get("discountPercent").asInt(),
                    () -> open(player, "DXB", "JFK").getBody().get("discountPercent").asInt(),
                    () -> open(player, "DXB", "CDG").getBody().get("discountPercent").asInt());

            List<Integer> discounts = inParallel(requests);

            assertThat(discounts).containsExactlyInAnyOrder(70, 60, 51);
            assertThat(routeRows(player)).isEqualTo(3);
        }
    }

    @Test
    void closingARouteDoesNotRestoreTheDiscountAndTheQuoteIsWhatIsCharged() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        String first = open(player, "DXB", "LHR").getBody().get("routeId").asText();
        awaitStatus(player, first, "ACTIVE");
        assertThat(delete(player, first).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode quote = get(player, "/api/network/routes/quote?from=DXB&to=JFK").getBody();
        assertThat(quote.get("routesOpenedAtHub").asInt()).isEqualTo(1);
        assertThat(quote.get("discountPercent").asInt()).isEqualTo(60);
        assertThat(quote.get("nextDiscountPercent").asInt()).isEqualTo(51);

        JsonNode opened = open(player, "DXB", "JFK").getBody();
        assertThat(opened.get("discountPercent").asInt()).isEqualTo(60);
        assertThat(opened.get("grossCost").asLong()).isEqualTo(quote.get("grossPrice").asLong());
        assertThat(opened.get("cost").asLong()).isEqualTo(quote.get("price").asLong());
        JsonNode debit = WALLET.awaitCommands(player, 2).get(1);
        assertThat(debit.at("/payload/amount").asLong()).isEqualTo(quote.get("price").asLong());

        ResponseEntity<JsonNode> tooClose = get(player, "/api/network/routes/quote?from=DXB&to=SHJ");
        assertThat(tooClose.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooClose.getBody().get("code").asText()).isEqualTo("network.too_close");
    }

    // --- audits ---------------------------------------------------------------------------------

    @Test
    void anAuditIsPaidThenCompletedWithItsResult() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");

        ResponseEntity<JsonNode> requested = requestAudit(player, "DXB", "LHR");

        assertThat(requested.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(requested.getBody().get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(requested.getBody().get("cost").asLong()).isEqualTo(AUDIT_FEE);
        String auditId = requested.getBody().get("auditId").asText();

        JsonNode audit = awaitStatusAt(player, "/api/network/audits/" + auditId, "COMPLETED");
        assertThat(audit.get("from").asText()).isEqualTo("DXB");
        assertThat(audit.get("to").asText()).isEqualTo("LHR");
        assertThat(audit.get("completedAt").isNull()).isFalse();
        JsonNode result = audit.get("result");
        assertThat(result.get("routeCategory").asInt()).isEqualTo(10);
        assertThat(result.get("trafficStars").asInt()).isEqualTo(5);
        assertThat(result.get("taxPerFlight").asLong()).isEqualTo(4_500);
        assertThat(result.get("demandEconomy").asLong()).isGreaterThan(result.get("demandBusiness").asLong());
        assertThat(result.get("demandBusiness").asLong()).isGreaterThan(result.get("demandFirst").asLong());
        assertThat(result.get("discountPercent").asInt()).isEqualTo(70);
        JsonNode quote = get(player, "/api/network/routes/quote?from=DXB&to=LHR").getBody();
        assertThat(result.get("distanceKm").asLong()).isEqualTo(quote.get("distanceKm").asLong());
        assertThat(result.get("grossPrice").asLong()).isEqualTo(quote.get("grossPrice").asLong());
        assertThat(result.get("price").asLong()).isEqualTo(quote.get("price").asLong());

        JsonNode debit = WALLET.commands(player).get(0);
        assertThat(debit.at("/payload/reason").asText()).isEqualTo("route.audit");
        assertThat(debit.at("/payload/amount").asLong()).isEqualTo(AUDIT_FEE);
        assertThat(WALLET.cash(player)).isEqualTo(STARTING_CASH - AUDIT_FEE);

        // Repeating an audit costs again; the list is newest first and can be filtered.
        String repeat = requestAudit(player, "DXB", "LHR").getBody().get("auditId").asText();
        awaitStatusAt(player, "/api/network/audits/" + repeat, "COMPLETED");
        assertThat(get(player, "/api/network/audits?from=DXB&to=LHR").getBody())
                .extracting(a -> a.get("auditId").asText()).containsExactly(repeat, auditId);
        assertThat(get(player, "/api/network/audits?to=JFK").getBody()).isEmpty();
        assertThat(WALLET.cash(player)).isEqualTo(STARTING_CASH - 2 * AUDIT_FEE);
    }

    @Test
    void auditErrorsAndOwnership() {
        String player = UUID.randomUUID().toString();
        ResponseEntity<JsonNode> noHub = requestAudit(player, "DXB", "LHR");
        assertThat(noHub.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(noHub.getBody().get("code").asText()).isEqualTo("network.hub_required");
        freeHub(player, "DXB");
        ResponseEntity<JsonNode> tooClose = requestAudit(player, "DXB", "SHJ");
        assertThat(tooClose.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooClose.getBody().get("code").asText()).isEqualTo("network.too_close");

        String auditId = requestAudit(player, "DXB", "JFK").getBody().get("auditId").asText();
        String stranger = UUID.randomUUID().toString();
        ResponseEntity<JsonNode> foreign = get(stranger, "/api/network/audits/" + auditId);
        assertThat(foreign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreign.getBody().get("code").asText()).isEqualTo("network.audit_not_found");
        assertThat(get(stranger, "/api/network/audits").getBody()).isEmpty();
    }

    @Test
    void aRejectedAuditIsCancelledWithoutAResult() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.setCash(player, 100);

        String auditId = requestAudit(player, "DXB", "LHR").getBody().get("auditId").asText();

        JsonNode audit = awaitStatusAt(player, "/api/network/audits/" + auditId, "CANCELLED");
        assertThat(audit.get("cancelReason").asText()).isEqualTo("wallet.insufficient_funds");
        assertThat(audit.get("result").isNull()).isTrue();
        assertThat(WALLET.cash(player)).isEqualTo(100);
    }

    @Test
    void anUnpaidAuditTimesOutAndALatePaymentIsRefundedOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.silence(player);
        String auditId = requestAudit(player, "DXB", "LHR").getBody().get("auditId").asText();
        String requestId = WALLET.awaitCommands(player, 1).get(0).at("/payload/requestId").asText();

        runTimeoutJobAfter(Duration.ofMinutes(11));

        JsonNode cancelled = get(player, "/api/network/audits/" + auditId).getBody();
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("network.payment_timeout");

        WALLET.answer(player, "wallet.WalletDebited", requestId, AUDIT_FEE, null);
        WALLET.answer(player, "wallet.WalletDebited", requestId, AUDIT_FEE, null);
        WALLET.awaitCommands(player, 2);
        Thread.sleep(2_000);
        List<JsonNode> commands = WALLET.commands(player);
        assertThat(commands).extracting(c -> c.get("eventType").asText())
                .containsExactly("wallet.DebitRequested", "wallet.CreditRequested");
        assertThat(commands.get(1).at("/payload/reason").asText()).isEqualTo("audit.refund");
        assertThat(commands.get(1).at("/payload/amount").asLong()).isEqualTo(AUDIT_FEE);
        assertThat(get(player, "/api/network/audits/" + auditId).getBody().get("result").isNull()).isTrue();
    }

    long hubRows(String player) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM network.hub WHERE player_id = CAST(:id AS uuid)")
                .setParameter("id", player).getSingleResult()).longValue());
    }
}
