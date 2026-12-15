package com.airlinemanager.fleet;

import com.airlinemanager.fleet.FleetServiceIntegrationTest.FakeWallet;
import com.airlinemanager.fleet.FleetServiceIntegrationTest.OffsetClock;
import com.airlinemanager.fleet.adapter.in.scheduling.DeliveryJob;
import com.airlinemanager.fleet.application.port.in.DeliverAircraftUseCase;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.airlinemanager.fleet.FleetServiceIntegrationTest.await;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.envelope;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.inParallel;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.json;
import static com.airlinemanager.fleet.FleetServiceIntegrationTest.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round 6 against real Postgres and Kafka (ADR 0020): the delivery job on several "replicas", a sale
 * racing an assignment, the sale end to end with the wallet credit, and the V5 migration on 6a rows.
 * Reuses {@link FleetServiceIntegrationTest}'s fake wallet, world stub and test clock. Scheduling is
 * off; the jobs run by hand. Delivery takes one second.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + FleetServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.fleet.scheduling.enabled=false",
        "app.fleet.delivery.light=PT1S",
        "app.fleet.delivery.medium=PT1S",
        "app.fleet.delivery.heavy=PT1S"
})
class FleetDeliveryAndSaleIntegrationTest {

    static final String FLEET_TOPIC = "fleet.aircraft.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String ROUTE_TOPIC = "network.route.events.v1";
    static final String WORLD_TOPIC = "world.world.events.v1";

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
        NewTopic routeEventsTopic() {
            return TopicBuilder.name(ROUTE_TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic worldEventsTopic() {
            return TopicBuilder.name(WORLD_TOPIC).partitions(1).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired DeliveryJob deliveryJob;
    @Autowired DeliverAircraftUseCase deliverAircraft;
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

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @AfterAll
    static void stop() {
        WALLET.stop();
        WORLD.stop(0);
    }

    // --- delivery ----------------------------------------------------------------------------------

    @Test
    void aPaidAircraftIsInDeliveryUntilTheJobDeliversIt() throws Exception {
        String player = UUID.randomUUID().toString();
        String id = order(player).getBody().get("aircraftId").asText();

        JsonNode inDelivery = awaitStatus(player, id, "IN_DELIVERY");
        assertThat(inDelivery.get("deliveryDueAt").isNull()).isFalse();
        assertThat(inDelivery.get("deliveredAt").isNull()).isTrue();
        Instant due = Instant.parse(inDelivery.get("deliveryDueAt").asText());

        clock.advance(Duration.between(Instant.now(), due).plusSeconds(1));
        deliveryJob.run();
        JsonNode delivered = aircraft(player, id);
        assertThat(delivered.get("status").asText()).isEqualTo("IN_SERVICE");
        assertThat(delivered.get("deliveryDueAt").isNull()).isTrue();
        assertThat(Instant.parse(delivered.get("deliveredAt").asText())).isAfterOrEqualTo(due);

        List<JsonNode> events = fleetEvents(player, 3);
        assertThat(events).extracting(e -> e.get("eventType").asText()).containsExactly(
                "fleet.AircraftOrdered", "fleet.AircraftDeliveryScheduled", "fleet.AircraftDelivered");
        assertThat(Instant.parse(events.get(1).at("/payload/deliveryDueAt").asText())).isEqualTo(due);
        assertThat(events.get(1).at("/payload/modelId").asText()).isEqualTo("KS-40");
    }

    @Test
    void twoDeliveryJobInstancesDeliverEachAircraftExactlyOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 30; i++) { // more than one batch of 25
            ids.add(order(player).getBody().get("aircraftId").asText());
        }
        for (String id : ids) {
            awaitStatus(player, id, "IN_DELIVERY");
        }
        clock.advance(Duration.ofSeconds(5));

        List<Callable<Integer>> runs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            runs.add(() -> {
                deliveryJob.run(); // leased: at most one at a time
                int delivered = 0; // as if a second replica's lease had expired: claim directly
                for (int b = 0; b < 3; b++) {
                    delivered += deliverAircraft.deliverDueBatch(25).delivered();
                }
                return delivered;
            });
        }
        inParallel(runs);

        for (String id : ids) {
            assertThat(aircraft(player, id).get("status").asText()).isEqualTo("IN_SERVICE");
            assertThat(count("SELECT count(*) FROM fleet.outbox_event WHERE event_type = 'fleet.AircraftDelivered'"
                    + " AND payload ->> 'aircraftId' = '" + id + "'")).as("one delivery of " + id).isEqualTo(1);
        }
        // Released = locked_until set to the (test) clock's now, not 30 s ahead.
        assertThat(count("SELECT count(*) FROM fleet.job_lease WHERE name = 'fleet.delivery'"
                + " AND locked_until > CAST('" + clock.instant() + "' AS timestamptz)")).as("the lease is released")
                .isZero();
    }

    @Test
    void theDeliveryClaimSkipsAnAircraftThatAnotherTransactionHolds() throws Exception {
        String player = UUID.randomUUID().toString();
        String held = order(player).getBody().get("aircraftId").asText();
        String free = order(player).getBody().get("aircraftId").asText();
        awaitStatus(player, held, "IN_DELIVERY");
        awaitStatus(player, free, "IN_DELIVERY");
        clock.advance(Duration.ofSeconds(5));

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            entityManager.createNativeQuery("SELECT 1 FROM fleet.aircraft WHERE aircraft_id = CAST(:id AS uuid) FOR UPDATE")
                    .setParameter("id", held).getResultList();
            locked.countDown();
            try {
                done.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
        try {
            long started = System.nanoTime();
            deliverAircraft.deliverDueBatch(25);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).as("never waits on the held row")
                    .isLessThan(Duration.ofSeconds(4));
            assertThat(aircraft(player, free).get("status").asText()).isEqualTo("IN_SERVICE");
            assertThat(aircraft(player, held).get("status").asText()).isEqualTo("IN_DELIVERY");
        } finally {
            done.countDown();
            holder.get(10, TimeUnit.SECONDS);
        }
        deliverAircraft.deliverDueBatch(25);
        assertThat(aircraft(player, held).get("status").asText()).isEqualTo("IN_SERVICE");
    }

    // --- sale --------------------------------------------------------------------------------------

    @Test
    void sellingCreditsTheValueAndTakesTheAircraftOffTheList() throws Exception {
        String player = UUID.randomUUID().toString();
        String id = delivered(player);
        String kept = delivered(player);
        long cashBefore = WALLET.cash(player);

        ResponseEntity<JsonNode> quote = get(player, "/api/fleet/aircraft/" + id + "/sale-quote");
        assertThat(quote.getStatusCode()).isEqualTo(HttpStatus.OK);
        long value = quote.getBody().get("value").asLong();
        assertThat(value).isEqualTo(960_000);
        assertThat(quote.getBody().get("partsValue").asLong()).isEqualTo(120_000);
        assertThat(quote.getBody().get("ageBand").asInt()).isEqualTo(1);
        assertThat(quote.getBody().get("wear").asInt()).isZero();

        ResponseEntity<JsonNode> tooHigh = sell(player, id, value + 1);
        assertThat(tooHigh.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(tooHigh.getBody().get("code").asText()).isEqualTo("fleet.sale_value_changed");

        ResponseEntity<JsonNode> sold = sell(player, id, value);
        assertThat(sold.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(sold.getBody().get("aircraftId").asText()).isEqualTo(id);
        assertThat(sold.getBody().get("value").asLong()).isEqualTo(value);
        String requestId = sold.getBody().get("requestId").asText();

        await("the sale credit", () -> WALLET.cash(player) == cashBefore + value);
        JsonNode credit = WALLET.commands(player).stream()
                .filter(c -> "wallet.CreditRequested".equals(c.get("eventType").asText())).findFirst().orElseThrow();
        assertThat(credit.at("/payload/reason").asText()).isEqualTo("aircraft.sale");
        assertThat(credit.at("/payload/amount").asLong()).isEqualTo(value);
        assertThat(credit.at("/payload/requestId").asText()).isEqualTo(requestId);

        assertThat(get(player, "/api/fleet/aircraft").getBody()).extracting(a -> a.get("aircraftId").asText())
                .containsExactly(kept);
        assertThat(aircraft(player, id).get("status").asText()).isEqualTo("SOLD");
        assertThat(sell(player, id, 0).getBody().get("code").asText()).isEqualTo("fleet.aircraft_not_in_service");

        JsonNode soldEvent = fleetEvents(player, 7).stream()
                .filter(e -> "fleet.AircraftSold".equals(e.get("eventType").asText())).findFirst().orElseThrow();
        assertThat(soldEvent.at("/payload/aircraftId").asText()).isEqualTo(id);
        assertThat(soldEvent.at("/payload/value").asLong()).isEqualTo(value);
        assertThat(soldEvent.at("/payload/requestId").asText()).isEqualTo(requestId);
        assertThat(soldEvent.at("/payload/modelId").asText()).isEqualTo("KS-40");
        assertThat(count("SELECT count(*) FROM fleet.aircraft_money_request WHERE purpose = 'SALE' AND state = 'PAID'"
                + " AND aircraft_id = CAST('" + id + "' AS uuid)")).isEqualTo(1);
    }

    @Test
    void aConcurrentSaleAndAssignmentHaveExactlyOneWinnerAndACleanConflict() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        WALLET.send(ROUTE_TOPIC, player, envelope("network.RouteOpened", "Route", player, """
                {"routeId":"%s","playerId":"%s","from":"LHR","to":"CDG","fromLat":0,"fromLon":0,"toLat":0,"toLon":0,
                 "distanceKm":344}""".formatted(route, player)));
        await("route replica", () -> get(player, "/api/fleet/models?routeId=" + route).getStatusCode() == HttpStatus.OK);

        int sales = 0;
        int assignments = 0;
        for (int round = 0; round < 6; round++) {
            String id = delivered(player);
            List<ResponseEntity<JsonNode>> results = inParallel(List.<Callable<ResponseEntity<JsonNode>>>of(
                    () -> sell(player, id, 0),
                    () -> put(player, "/api/fleet/aircraft/" + id + "/assignment",
                            Map.of("routeId", route, "weeklyRotations", 10))));
            ResponseEntity<JsonNode> sale = results.get(0);
            ResponseEntity<JsonNode> assignment = results.get(1);
            JsonNode after = aircraft(player, id);

            if (sale.getStatusCode() == HttpStatus.ACCEPTED) {
                sales++;
                assertThat(assignment.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(assignment.getBody().get("code").asText()).isEqualTo("fleet.aircraft_not_in_service");
                assertThat(after.get("status").asText()).isEqualTo("SOLD");
                assertThat(after.get("assignment").isNull()).isTrue();
            } else {
                assignments++;
                assertThat(sale.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(sale.getBody().get("code").asText()).isEqualTo("fleet.aircraft_assigned");
                assertThat(assignment.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(after.get("status").asText()).isEqualTo("IN_SERVICE");
                assertThat(after.at("/assignment/routeId").asText()).isEqualTo(route);
            }
        }
        assertThat(sales + assignments).isEqualTo(6);
    }

    // --- V5 on 6a data -------------------------------------------------------------------------------

    @Test
    void v5KeepsExistingRowsAndEnforcesTheNewStates() throws Exception {
        String schema = "fleet_v5_" + Long.toHexString(System.nanoTime());
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("4").load().migrate();
        UUID inService = UUID.randomUUID();
        UUID assigned = UUID.randomUUID();
        UUID pending = UUID.randomUUID();
        UUID cancelled = UUID.randomUUID();
        try (Connection c = ownConnection(); Statement s = c.createStatement()) {
            s.execute("SET search_path TO " + schema);
            s.execute(aircraftRow(inService, "AM-0001", "'IN_SERVICE'", "NULL", "NULL", "now()"));
            s.execute(aircraftRow(assigned, "AM-0002", "'IN_SERVICE'", "NULL",
                    "'" + UUID.randomUUID() + "'", "now()"));
            s.execute(aircraftRow(pending, "AM-0003", "'PENDING_PAYMENT'", "NULL", "NULL", "NULL"));
            s.execute(aircraftRow(cancelled, "AM-0004", "'CANCELLED'", "'fleet.payment_timeout'", "NULL", "NULL"));
            s.execute(request(inService, "'PAID'", "now()"));
            s.execute(request(assigned, "'PAID'", "now()"));
            s.execute(request(pending, "'PENDING'", "NULL"));
            s.execute(request(cancelled, "'EXPIRED'", "now()"));
        }

        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("5").load().migrate();

        try (Connection c = ownConnection(); Statement s = c.createStatement()) {
            s.execute("SET search_path TO " + schema);
            assertThat(status(s, inService)).isEqualTo("IN_SERVICE|null|null");
            assertThat(status(s, assigned)).isEqualTo("IN_SERVICE|null|null");
            assertThat(status(s, pending)).isEqualTo("PENDING_PAYMENT|null|null");
            assertThat(status(s, cancelled)).isEqualTo("CANCELLED|null|null");

            // A paid purchase can now wait for delivery, and a delivered aircraft can be sold.
            s.execute("UPDATE aircraft SET status = 'IN_DELIVERY', delivery_due_at = now() WHERE aircraft_id = '"
                    + pending + "'");
            s.execute("UPDATE aircraft SET status = 'SOLD', sold_at = now() WHERE aircraft_id = '" + inService + "'");
            s.execute(saleRequest(inService));
            assertThatThrownBy(() -> s.execute(saleRequest(inService))).isInstanceOf(SQLException.class)
                    .hasMessageContaining("ux_money_request_sale");
            assertThatThrownBy(() -> s.execute("UPDATE aircraft SET status = 'SOLD' WHERE aircraft_id = '"
                    + assigned + "'")).isInstanceOf(SQLException.class); // no sold_at, and assigned
            assertThatThrownBy(() -> s.execute("UPDATE aircraft SET status = 'IN_DELIVERY' WHERE aircraft_id = '"
                    + cancelled + "'")).isInstanceOf(SQLException.class); // no due time
            assertThatThrownBy(() -> s.execute("UPDATE aircraft SET status = 'FLYING' WHERE aircraft_id = '"
                    + cancelled + "'")).isInstanceOf(SQLException.class);
            try (ResultSet plan = s.executeQuery("SELECT count(*) FROM pg_indexes WHERE schemaname = '" + schema
                    + "' AND indexname = 'ix_aircraft_delivery_due'")) {
                plan.next();
                assertThat(plan.getLong(1)).isEqualTo(1);
            }
            s.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    /** Not from the application's pool: the {@code SET search_path} would stay on the pooled connection. */
    private static Connection ownConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static String aircraftRow(UUID id, String registration, String status, String cancelReason, String routeId,
                                      String deliveredAt) {
        boolean onRoute = !"NULL".equals(routeId);
        return "INSERT INTO aircraft (aircraft_id, player_id, model_id, model_name, range_km, cruise_kmh, category,"
                + " cabin_units, max_business, max_first, registration, price, economy_seats, business_seats,"
                + " first_seats, status, cancel_reason, route_id, weekly_rotations, round_trip_minutes,"
                + " banked_flown_minutes, segment_started_at, age_started_at, last_check_at, ordered_at, delivered_at)"
                + " VALUES ('" + id + "', '" + UUID.randomUUID() + "', 'KS-40', 'Kestrel 40', 1600, 520, 3, 48, 8, 0, '"
                + registration + "', 1200000, 30, 6, 0, " + status + ", " + cancelReason + ", " + routeId + ", "
                + (onRoute ? "10" : "NULL") + ", " + (onRoute ? "200" : "NULL") + ", 0, now(), now(), NULL, now(), "
                + deliveredAt + ")";
    }

    private static String request(UUID aircraftId, String state, String resolvedAt) {
        return "INSERT INTO aircraft_money_request (request_id, aircraft_id, purpose, amount, state, requested_at,"
                + " resolved_at) VALUES ('" + UUID.randomUUID() + "', '" + aircraftId + "', 'PURCHASE', 1200000, "
                + state + ", now(), " + resolvedAt + ")";
    }

    private static String saleRequest(UUID aircraftId) {
        return "INSERT INTO aircraft_money_request (request_id, aircraft_id, purpose, amount, state, requested_at,"
                + " resolved_at) VALUES ('" + UUID.randomUUID() + "', '" + aircraftId + "', 'SALE', 960000, 'PAID',"
                + " now(), now())";
    }

    private static String status(Statement s, UUID id) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT status, delivery_due_at, sold_at FROM aircraft WHERE aircraft_id = '"
                + id + "'")) {
            r.next();
            return r.getString(1) + "|" + r.getString(2) + "|" + r.getString(3);
        }
    }

    // --- helpers -----------------------------------------------------------------------------------

    /** Ordered, paid and delivered (the job run by hand). */
    String delivered(String player) throws InterruptedException {
        String id = order(player).getBody().get("aircraftId").asText();
        awaitStatus(player, id, "IN_DELIVERY");
        clock.advance(Duration.ofSeconds(2)); // stays ahead until the test ends: time never runs backwards
        deliverAircraft.deliverDueBatch(25);
        assertThat(aircraft(player, id).get("status").asText()).isEqualTo("IN_SERVICE");
        return id;
    }

    HttpHeaders auth(String player) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(player));
        return headers;
    }

    ResponseEntity<JsonNode> order(String player) {
        return http.exchange("/api/fleet/aircraft", HttpMethod.POST, new HttpEntity<>(
                Map.of("modelId", "KS-40", "economy", 30, "business", 6, "first", 0), auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> sell(String player, String aircraftId, long minValue) {
        return http.exchange("/api/fleet/aircraft/" + aircraftId + "/sale", HttpMethod.POST,
                new HttpEntity<>(Map.of("minValue", minValue), auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> put(String player, String path, Object body) {
        return http.exchange(path, HttpMethod.PUT, new HttpEntity<>(body, auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> get(String player, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(auth(player)), JsonNode.class);
    }

    JsonNode aircraft(String player, String aircraftId) {
        return get(player, "/api/fleet/aircraft/" + aircraftId).getBody();
    }

    JsonNode awaitStatus(String player, String aircraftId, String status) throws InterruptedException {
        JsonNode[] last = new JsonNode[1];
        await("aircraft " + aircraftId + " to become " + status, () -> {
            last[0] = aircraft(player, aircraftId);
            return status.equals(last[0].get("status").asText());
        });
        return last[0];
    }

    long count(String sql) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }

    List<JsonNode> fleetEvents(String player, int expected) throws InterruptedException {
        List<JsonNode> events = new ArrayList<>();
        await(expected + " fleet events of " + player, () -> {
            events.clear();
            try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                    ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                    ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                    ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                    ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                    ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
                consumer.subscribe(List.of(FLEET_TOPIC));
                long deadline = System.currentTimeMillis() + 2_000;
                while (System.currentTimeMillis() < deadline) {
                    consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                        if (player.equals(r.key())) {
                            events.add(json(r.value()));
                        }
                    });
                }
            }
            return events.size() >= expected;
        });
        assertThat(events).hasSize(expected);
        return events;
    }
}
