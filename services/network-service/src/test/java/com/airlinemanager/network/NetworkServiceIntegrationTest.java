package com.airlinemanager.network;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The route saga against real Postgres and Kafka (ADR 0008), with the hub rule of ADR 0015: every
 * player first gets a free hub at the route's origin.
 */
@Tag("integration")
class NetworkServiceIntegrationTest extends NetworkIntegrationTestSupport {

    @Test
    void paidRouteBecomesActiveAndCanBeClosed() throws Exception {
        String player = UUID.randomUUID().toString();
        String hubId = freeHub(player, "DXB");

        ResponseEntity<JsonNode> opened = open(player, "dxb", "LHR");

        assertThat(opened.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String routeId = opened.getBody().get("routeId").asText();
        long cost = opened.getBody().get("cost").asLong();
        long gross = opened.getBody().get("grossCost").asLong();
        assertThat(opened.getBody().get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(opened.getBody().get("discountPercent").asInt()).isEqualTo(70);
        assertThat(gross).isBetween(50_000 + 100 * 5_460L, 50_000 + 100 * 5_520L);
        assertThat(cost).isEqualTo(gross - gross * 70 / 100);

        JsonNode route = awaitStatus(player, routeId, "ACTIVE");
        assertThat(route.get("hubId").asText()).isEqualTo(hubId);
        assertThat(route.get("from").asText()).isEqualTo("DXB");
        assertThat(route.get("to").asText()).isEqualTo("LHR");
        assertThat(route.get("cost").asLong()).isEqualTo(cost);
        assertThat(route.get("grossCost").asLong()).isEqualTo(gross);
        assertThat(route.get("openedAt").isNull()).isFalse();
        assertThat(route.get("cancelReason").isNull()).isTrue();
        assertThat(WALLET.cash(player)).isEqualTo(STARTING_CASH - cost); // the first hub was free

        JsonNode debit = WALLET.commands(player).get(0);
        assertThat(debit.get("eventType").asText()).isEqualTo("wallet.DebitRequested");
        assertThat(debit.get("eventVersion").asInt()).isEqualTo(1);
        assertThat(debit.get("producer").asText()).isEqualTo("network-service");
        assertThat(debit.at("/payload/playerId").asText()).isEqualTo(player);
        assertThat(debit.at("/payload/currency").asText()).isEqualTo("CASH");
        assertThat(debit.at("/payload/amount").asLong()).isEqualTo(cost);
        assertThat(debit.at("/payload/reason").asText()).isEqualTo("route.open");

        assertThat(delete(player, routeId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(get(player, "/api/network/routes/" + routeId).getBody().get("status").asText()).isEqualTo("CLOSED");
        ResponseEntity<JsonNode> again = delete(player, routeId);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().get("code").asText()).isEqualTo("network.route_not_active");

        List<JsonNode> events = routeEvents(player, 3);
        assertThat(events).extracting(e -> e.get("eventType").asText()).containsExactly(
                "network.RouteOpeningRequested", "network.RouteOpened", "network.RouteClosed");
        assertThat(events).allSatisfy(e -> {
            assertThat(e.get("eventVersion").asInt()).isEqualTo(1);
            assertThat(e.get("aggregateId").asText()).isEqualTo(player);
            assertThat(e.at("/payload/routeId").asText()).isEqualTo(routeId);
            assertThat(e.at("/payload/playerId").asText()).isEqualTo(player);
        });
        JsonNode requested = events.get(0).get("payload");
        assertThat(requested.get("from").asText()).isEqualTo("DXB");
        assertThat(requested.get("to").asText()).isEqualTo("LHR");
        assertThat(requested.get("cost").asLong()).isEqualTo(cost);
        assertThat(requested.get("grossCost").asLong()).isEqualTo(gross);
        assertThat(requested.get("discountPercent").asInt()).isEqualTo(70);
        assertThat(requested.get("hubId").asText()).isEqualTo(hubId);
        assertThat(requested.get("requestId").asText()).isEqualTo(debit.at("/payload/requestId").asText());
        JsonNode open = events.get(1).get("payload");
        assertThat(open.get("fromLat").asDouble()).isEqualTo(25.2528);
        assertThat(open.get("fromLon").asDouble()).isEqualTo(55.3644);
        assertThat(open.get("toLat").asDouble()).isEqualTo(51.47);
        assertThat(open.get("toLon").asDouble()).isEqualTo(-0.4543);
        assertThat(open.get("distanceKm").asLong()).isEqualTo(route.get("distanceKm").asLong());
        assertThat(open.get("hubId").asText()).isEqualTo(hubId);
    }

    @Test
    void routeWithoutEnoughCashIsCancelledCostsNothingAndGivesItsDiscountStepBack() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "LHR");
        WALLET.setCash(player, 100);

        String routeId = open(player, "LHR", "JFK").getBody().get("routeId").asText();

        JsonNode route = awaitStatus(player, routeId, "CANCELLED");
        assertThat(route.get("cancelReason").asText()).isEqualTo("wallet.insufficient_funds");
        assertThat(route.get("openedAt").isNull()).isTrue();
        assertThat(WALLET.cash(player)).isEqualTo(100);
        List<JsonNode> events = routeEvents(player, 2);
        assertThat(events).extracting(e -> e.get("eventType").asText())
                .containsExactly("network.RouteOpeningRequested", "network.RouteOpeningCancelled");
        assertThat(events.get(1).at("/payload/reason").asText()).isEqualTo("wallet.insufficient_funds");

        // The pair is free again and the discount is still 70 %: with enough cash the next attempt opens.
        WALLET.setCash(player, STARTING_CASH);
        ResponseEntity<JsonNode> second = open(player, "LHR", "JFK");
        assertThat(second.getBody().get("discountPercent").asInt()).isEqualTo(70);
        awaitStatus(player, second.getBody().get("routeId").asText(), "ACTIVE");
    }

    @Test
    void unansweredPaymentTimesOutAndALatePaymentIsRefundedOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.silence(player); // e.g. the debit request was dead-lettered by the wallet
        String routeId = open(player, "DXB", "JFK").getBody().get("routeId").asText();
        JsonNode debit = WALLET.awaitCommands(player, 1).get(0);
        String requestId = debit.at("/payload/requestId").asText();
        long cost = debit.at("/payload/amount").asLong();

        timeoutJob.run();
        assertThat(get(player, "/api/network/routes/" + routeId).getBody().get("status").asText())
                .isEqualTo("PENDING_PAYMENT"); // not overdue yet

        runTimeoutJobAfter(Duration.ofMinutes(11));
        JsonNode cancelled = get(player, "/api/network/routes/" + routeId).getBody();
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("network.payment_timeout");

        // The debit is applied after all (e.g. replayed from the DLT), twice.
        WALLET.answer(player, "wallet.WalletDebited", requestId, cost, null);
        WALLET.answer(player, "wallet.WalletDebited", requestId, cost, null);

        WALLET.awaitCommands(player, 2);
        Thread.sleep(2_000); // give a wrong second refund time to show up
        List<JsonNode> commands = WALLET.commands(player);
        assertThat(commands).extracting(c -> c.get("eventType").asText())
                .containsExactly("wallet.DebitRequested", "wallet.CreditRequested");
        JsonNode refund = commands.get(1).get("payload");
        assertThat(refund.get("reason").asText()).isEqualTo("route.refund");
        assertThat(refund.get("amount").asLong()).isEqualTo(cost);
        assertThat(refund.get("currency").asText()).isEqualTo("CASH");
        assertThat(refund.get("requestId").asText()).isNotEqualTo(requestId);
        assertThat(get(player, "/api/network/routes/" + routeId).getBody().get("status").asText()).isEqualTo("CANCELLED");

        List<JsonNode> events = routeEvents(player, 2);
        assertThat(events).extracting(e -> e.get("eventType").asText())
                .containsExactly("network.RouteOpeningRequested", "network.RouteOpeningCancelled");
        assertThat(events.get(1).at("/payload/reason").asText()).isEqualTo("network.payment_timeout");
    }

    @Test
    void simultaneousRequestsForOnePairCreateOneRoute() throws Exception {
        for (int round = 0; round < 3; round++) {
            String player = UUID.randomUUID().toString();
            freeHub(player, "DXB");
            WALLET.silence(player); // keep the route pending: it must still block the pair
            List<Callable<HttpStatus>> requests = List.of(
                    () -> HttpStatus.valueOf(open(player, "DXB", "LHR").getStatusCode().value()),
                    () -> HttpStatus.valueOf(open(player, "dxb", "LHR").getStatusCode().value()),
                    () -> HttpStatus.valueOf(open(player, "dxb", "lhr").getStatusCode().value()),
                    () -> HttpStatus.valueOf(open(player, "DXB", "lhr").getStatusCode().value()));

            List<HttpStatus> statuses = inParallel(requests);

            assertThat(statuses).filteredOn(s -> s == HttpStatus.ACCEPTED).hasSize(1);
            assertThat(statuses).filteredOn(s -> s == HttpStatus.CONFLICT).hasSize(3);
            assertThat(routeRows(player)).isEqualTo(1);
        }
    }

    @Test
    void requestErrorsAndOwnership() {
        String player = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> noHub = open(player, "DXB", "LHR");
        assertThat(noHub.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(noHub.getBody().get("code").asText()).isEqualTo("network.hub_required");

        freeHub(player, "DXB");
        ResponseEntity<JsonNode> unknown = open(player, "DXB", "XXX");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknown.getBody().get("code").asText()).isEqualTo("network.airport_not_found");
        ResponseEntity<JsonNode> same = open(player, "DXB", "dxb");
        assertThat(same.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(same.getBody().get("code").asText()).isEqualTo("network.same_airport");
        ResponseEntity<JsonNode> tooClose = open(player, "DXB", "SHJ");
        assertThat(tooClose.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooClose.getBody().get("code").asText()).isEqualTo("network.too_close");
        ResponseEntity<JsonNode> notAHub = open(player, "LHR", "DXB");
        assertThat(notAHub.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(notAHub.getBody().get("code").asText()).isEqualTo("network.hub_required");

        String routeId = open(player, "DXB", "LHR").getBody().get("routeId").asText();
        String stranger = UUID.randomUUID().toString();
        assertThat(get(stranger, "/api/network/routes/" + routeId).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(delete(stranger, routeId).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/network/routes").getBody()).isEmpty();
        assertThat(get(player, "/api/network/routes").getBody()).hasSize(1);
        assertThat(routeRows(player)).isEqualTo(1);
    }

    @Test
    void foreignAnswersAreIgnoredAndUnprocessableOnesDeadLettered() throws Exception {
        String player = UUID.randomUUID().toString();
        String badKey = "bad-" + UUID.randomUUID();
        WALLET.answer(player, "wallet.WalletDebited", UUID.randomUUID().toString(), 1, null); // someone else's request
        WALLET.send(WALLET_EVENTS, badKey, "this is not json");

        List<ConsumerRecord<String, String>> dead = readTopic(WALLET_DLT, Duration.ofSeconds(10),
                r -> badKey.equals(r.key()) || player.equals(r.key()));
        assertThat(dead).extracting(ConsumerRecord::key).containsExactly(badKey);

        // The listener is still healthy.
        freeHub(player, "DXB");
        String routeId = open(player, "DXB", "LHR").getBody().get("routeId").asText();
        awaitStatus(player, routeId, "ACTIVE");
    }

    @Test
    void everythingLivesInTheNetworkSchema() {
        Object publicInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('public.processed_event') AS text)").getSingleResult());
        assertThat(publicInbox).isNull();
        for (String table : List.of("network.route", "network.hub", "network.route_audit")) {
            Object found = tx.execute(s -> entityManager
                    .createNativeQuery("SELECT CAST(to_regclass('" + table + "') AS text)").getSingleResult());
            assertThat(found).as(table).isNotNull();
        }
    }
}
