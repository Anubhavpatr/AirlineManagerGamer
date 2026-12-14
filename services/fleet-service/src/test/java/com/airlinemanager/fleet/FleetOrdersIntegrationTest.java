package com.airlinemanager.fleet;

import com.airlinemanager.fleet.FleetServiceIntegrationTest.FakeWallet;
import com.airlinemanager.fleet.FleetServiceIntegrationTest.OffsetClock;
import com.airlinemanager.fleet.adapter.in.scheduling.OrderFulfilmentJob;
import com.airlinemanager.fleet.adapter.in.scheduling.PaymentTimeoutJob;
import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static com.airlinemanager.fleet.FleetServiceIntegrationTest.await;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.envelope;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.inParallel;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.token;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 11 (brief F-a to F-c, ADR 0039) against real Postgres and Kafka: an order paid through the outbox and
 * the fake wallet, fulfilled by several "replicas" at once (each aircraft created once), rejected, timed out and
 * refunded after a late debit, and the discount cap replicated from {@code research.ResearchCompleted}.
 * Scheduling is off; the jobs run by hand. Reuses {@link FleetServiceIntegrationTest}'s fake wallet, world stub
 * and test clock (which only ever moves forward here).
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + FleetServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.fleet.scheduling.enabled=false",
        "app.fleet.payment-timeout=10m"
})
class FleetOrdersIntegrationTest {

    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String RESEARCH_TOPIC = "research.research.events.v1";
    static final String WORLD_TOPIC = "world.world.events.v1";
    static final String ROUTE_TOPIC = "network.route.events.v1";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static final HttpServer WORLD = FleetServiceIntegrationTest.startWorld();
    static final FakeWallet WALLET = new FakeWallet();
    static volatile boolean worldStarted;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=fleet");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("app.fleet.world-url", () -> "http://localhost:" + WORLD.getAddress().getPort());
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        OffsetClock testClock() {
            return new OffsetClock();
        }

        @Bean
        NewTopic walletEventsTopic() {
            return TopicBuilder.name(WALLET_EVENTS).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic researchEventsTopic() {
            return TopicBuilder.name(RESEARCH_TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic worldEventsTopic() {
            return TopicBuilder.name(WORLD_TOPIC).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic routeEventsTopic() {
            return TopicBuilder.name(ROUTE_TOPIC).partitions(3).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OrderFulfilmentJob fulfilmentJob;
    @Autowired FulfilOrdersUseCase fulfilOrders;
    @Autowired PaymentTimeoutJob paymentTimeoutJob;
    @Autowired OffsetClock clock;

    @BeforeEach
    void start() throws InterruptedException {
        WALLET.startOnce(KAFKA.getBootstrapServers());
        if (!worldStarted) {
            WALLET.send(WORLD_TOPIC, "main", envelope("world.GameWorldStarted", "World", "main", """
                    {"worldId":"main","gameEpoch":"2066-01-01T00:00:00Z","startedAt":"%s","speed":60}"""
                    .formatted(Instant.now().minus(Duration.ofDays(1)))));
            await("game clock cached", () -> count("SELECT count(*) FROM fleet.game_clock") == 1);
            worldStarted = true;
        }
    }

    @AfterAll
    static void stop() {
        WALLET.stop();
        WORLD.stop(0);
    }

    // --- quote and the paid order -----------------------------------------------------------------------

    @Test
    void anOrderOfThreeIsPaidOnceAndGetsThreeAircraftInDelivery() throws Exception {
        String player = UUID.randomUUID().toString();
        long cashBefore = WALLET.cash(player);

        ResponseEntity<JsonNode> quote = quote(player, "KS-40", "3");
        assertThat(quote.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(quote.getBody().get("discountBp").asInt()).isEqualTo(300);
        long total = quote.getBody().get("total").asLong();

        ResponseEntity<JsonNode> placed = order(player, 3);
        assertThat(placed.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(placed.getBody().get("status").asText()).isEqualTo("PAYMENT_PENDING");
        assertThat(placed.getBody().get("total").asLong()).isEqualTo(total);
        String orderId = placed.getBody().get("orderId").asText();

        awaitOrderStatus(player, orderId, "PAID");
        List<JsonNode> commands = WALLET.awaitCommands(player, 1);
        assertThat(commands).singleElement().satisfies(c -> {
            assertThat(c.get("eventType").asText()).isEqualTo("wallet.DebitRequested");
            assertThat(c.at("/payload/reason").asText()).isEqualTo("aircraft.purchase");
            assertThat(c.at("/payload/amount").asLong()).isEqualTo(total);
        });
        assertThat(WALLET.cash(player)).isEqualTo(cashBefore - total);

        fulfilmentJob.run();

        JsonNode done = order(player, orderId).getBody();
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(done.get("created").asInt()).isEqualTo(3);
        assertThat(done.get("aircraftIds")).hasSize(3);
        for (JsonNode id : done.get("aircraftIds")) {
            JsonNode plane = http.exchange("/api/fleet/aircraft/" + id.asText(), HttpMethod.GET,
                    new HttpEntity<>(auth(player)), JsonNode.class).getBody();
            assertThat(plane.get("status").asText()).isEqualTo("IN_DELIVERY");
            assertThat(plane.get("price").asLong()).isEqualTo(total / 3);
        }
        assertThat(count("SELECT count(*) FROM fleet.outbox_event WHERE event_type = 'fleet.AircraftOrdered'"
                + " AND aggregate_id = '" + player + "'")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM fleet.outbox_event WHERE event_type = 'fleet.AircraftDeliveryScheduled'"
                + " AND aggregate_id = '" + player + "'")).isEqualTo(3);
        assertThat(WALLET.commands(player)).hasSize(1); // no debit per aircraft
    }

    @Test
    void twoFulfilmentJobsCreateEachAircraftOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        List<String> orderIds = new ArrayList<>();
        for (int i = 0; i < 12; i++) { // 12 orders × 3 = 36 aircraft, under one run's 40
            orderIds.add(order(player, 3).getBody().get("orderId").asText());
        }
        for (String id : orderIds) {
            awaitOrderStatus(player, id, "PAID");
        }

        List<Callable<Integer>> runs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            runs.add(() -> {
                fulfilmentJob.run(); // leased: at most one at a time
                int created = 0; // as if another replica's lease had expired: claim and step directly
                for (AircraftOrderId id : fulfilOrders.claimPaid(null, 25)) {
                    for (int n = 0; n < 3; n++) {
                        if (fulfilOrders.fulfilNext(id).createdAircraft()) {
                            created++;
                        }
                    }
                }
                return created;
            });
        }
        inParallel(runs);
        fulfilmentJob.run(); // whatever a skipped (held) order still needs

        assertThat(count("SELECT count(*) FROM fleet.aircraft WHERE player_id = '" + player + "'")).isEqualTo(36);
        for (String id : orderIds) {
            JsonNode o = order(player, id).getBody();
            assertThat(o.get("status").asText()).isEqualTo("COMPLETED");
            for (JsonNode aircraftId : o.get("aircraftIds")) {
                assertThat(count("SELECT count(*) FROM fleet.outbox_event WHERE event_type = 'fleet.AircraftOrdered'"
                        + " AND payload ->> 'aircraftId' = '" + aircraftId.asText() + "'"))
                        .as("one AircraftOrdered for " + aircraftId).isEqualTo(1);
            }
        }
        assertThat(count("SELECT count(DISTINCT registration) FROM fleet.aircraft WHERE player_id = '" + player + "'"))
                .isEqualTo(36);
    }

    // --- rejected, timed out, late ------------------------------------------------------------------------

    @Test
    void anOrderTheWalletRefusesIsRejectedAndCreatesNothing() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.setCash(player, 1_000);

        String orderId = order(player, 2).getBody().get("orderId").asText();

        awaitOrderStatus(player, orderId, "REJECTED");
        fulfilmentJob.run();
        assertThat(count("SELECT count(*) FROM fleet.aircraft WHERE player_id = '" + player + "'")).isZero();
    }

    @Test
    void anUnansweredOrderTimesOutAndALateDebitIsRefunded() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.silence(player);
        JsonNode placed = order(player, 2).getBody();
        String orderId = placed.get("orderId").asText();
        long total = placed.get("total").asLong();
        String requestId = WALLET.awaitCommands(player, 1).get(0).at("/payload/requestId").asText();

        clock.advance(Duration.ofMinutes(11));
        paymentTimeoutJob.run();
        assertThat(order(player, orderId).getBody().get("status").asText()).isEqualTo("TIMED_OUT");

        WALLET.answer(player, "wallet.WalletDebited", requestId, total, null);

        List<JsonNode> commands = WALLET.awaitCommands(player, 2);
        assertThat(commands.get(1).get("eventType").asText()).isEqualTo("wallet.CreditRequested");
        assertThat(commands.get(1).at("/payload/reason").asText()).isEqualTo("aircraft.refund");
        assertThat(commands.get(1).at("/payload/amount").asLong()).isEqualTo(total);
        assertThat(order(player, orderId).getBody().get("status").asText()).isEqualTo("TIMED_OUT");
    }

    // --- the cap ----------------------------------------------------------------------------------------

    @Test
    void theCapComesFromResearchAndTheLargestWins() throws Exception {
        String player = UUID.randomUUID().toString();
        assertThat(quote(player, "KS-40", "10").getBody().get("capBp").asInt()).isEqualTo(600);

        researchCompleted(player, "GEN-FLEET-2", 1_000);
        await("cap 1000", () -> quoteCap(player) == 1_000);
        researchCompleted(player, "GEN-FLEET-1", 800); // older, smaller: ignored
        researchCompleted(player, "GEN-FLEET-1", 800);
        Thread.sleep(1_000);

        assertThat(quoteCap(player)).isEqualTo(1_000);
        assertThat(quote(player, "KS-40", "10").getBody().get("discountBp").asInt()).isEqualTo(1_000);
        assertThat(count("SELECT count(*) FROM fleet.purchase_discount_cap WHERE player_id = '" + player + "'"))
                .isEqualTo(1);
    }

    @Test
    void badQuantitiesAndUnknownOrdersAreRefused() {
        String player = UUID.randomUUID().toString();
        ResponseEntity<JsonNode> eleven = order(player, 11);
        assertThat(eleven.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(eleven.getBody().get("code").asText()).isEqualTo("fleet.invalid_quantity");
        assertThat(order(player, UUID.randomUUID().toString()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // --- helpers ----------------------------------------------------------------------------------------

    void researchCompleted(String player, String researchId, int capBp) {
        WALLET.send(RESEARCH_TOPIC, player, envelope("research.ResearchCompleted", "PlayerResearch", player, """
                {"playerId":"%s","researchId":"%s","track":"GENERAL","level":2,"completedAt":"%s",
                 "effects":[{"kind":"PURCHASE_DISCOUNT_CAP_BP","ref":null,"value":%d}]}"""
                .formatted(player, researchId, Instant.now(), capBp)));
    }

    int quoteCap(String player) {
        return quote(player, "KS-40", "2").getBody().get("capBp").asInt();
    }

    HttpHeaders auth(String player) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(player));
        return headers;
    }

    ResponseEntity<JsonNode> quote(String player, String modelId, String quantity) {
        return http.exchange("/api/fleet/orders/quote?modelId=" + modelId + "&quantity=" + quantity, HttpMethod.GET,
                new HttpEntity<>(auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> order(String player, int quantity) {
        return http.exchange("/api/fleet/orders", HttpMethod.POST, new HttpEntity<>(Map.of("modelId", "KS-40",
                "economy", 30, "business", 6, "first", 0, "quantity", quantity), auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> order(String player, String orderId) {
        return http.exchange("/api/fleet/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(auth(player)),
                JsonNode.class);
    }

    void awaitOrderStatus(String player, String orderId, String status) throws InterruptedException {
        await("order " + orderId + " " + status,
                () -> status.equals(order(player, orderId).getBody().get("status").asText()));
    }

    long count(String sql) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }
}
