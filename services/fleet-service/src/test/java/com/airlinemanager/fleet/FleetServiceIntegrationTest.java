package com.airlinemanager.fleet;

import com.airlinemanager.fleet.adapter.in.scheduling.DeliveryJob;
import com.airlinemanager.fleet.adapter.in.scheduling.PaymentTimeoutJob;
import com.airlinemanager.fleet.adapter.in.scheduling.WornOutAircraftJob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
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
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * fleet-service against real Postgres and Kafka: a fake wallet answers debit requests on
 * {@code wallet.wallet.events.v1}, a JDK stub plays world-service (with the additive
 * {@code runwayCategory}), and the test publishes network route events and the World clock itself.
 * The jobs are run by hand with a test clock (their schedules are switched off). Delivery takes one
 * second here (ADR 0020); {@link #awaitStatus} runs the delivery job while it waits for {@code IN_SERVICE}.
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
class FleetServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String FLEET_TOPIC = "fleet.aircraft.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String ROUTE_TOPIC = "network.route.events.v1";
    static final String WORLD_TOPIC = "world.world.events.v1";
    static final String RESEARCH_TOPIC = "research.research.events.v1";
    static final String ROUTE_DLT = "network.route.events.v1.fleet-service.dlt";
    static final long STARTING_CASH = 50_000_000;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static final HttpServer WORLD = startWorld();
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

    /** Test clock, and the topics other services own. */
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

        @Bean
        NewTopic researchEventsTopic() {
            return TopicBuilder.name(RESEARCH_TOPIC).partitions(3).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired PaymentTimeoutJob timeoutJob;
    @Autowired WornOutAircraftJob wornOutJob;
    @Autowired DeliveryJob deliveryJob;
    @Autowired com.airlinemanager.fleet.application.port.in.ExpireOverduePaymentUseCase expireOverduePayment;
    @Autowired com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase replicateRoutes;
    @Autowired OffsetClock clock;
    static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeEach
    void start() throws InterruptedException {
        WALLET.startOnce(KAFKA.getBootstrapServers());
        if (!worldStarted) {
            // The game world started a day ago at speed 60 (one game hour per real minute).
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

    // --- tests ---------------------------------------------------------------------------------

    /**
     * Round 8 (brief section C.1, ADR 0028): a gated model is refused with {@code fleet.model_locked} and shown
     * locked; research-service's exact {@code ResearchCompleted} JSON (with an unknown kind and a null entry)
     * unlocks it for that player only, and the order then goes through.
     */
    @Test
    void aResearchUnlockLetsThePlayerOrderAGatedModel() throws Exception {
        String player = UUID.randomUUID().toString();
        ResponseEntity<JsonNode> refused = order(player, "MR-170", 150, 15, 0);
        assertThat(refused.getStatusCode().value()).isEqualTo(409);
        assertThat(refused.getBody().get("code").asText()).isEqualTo("fleet.model_locked");
        assertThat(refused.getBody().get("unlockResearchId").asText()).isEqualTo("AIR-MR-170");
        assertThat(lockedModel(player, "MR-170")).isTrue();
        assertThat(get(player, "/api/fleet/models").getBody().findValuesAsText("unlockResearchId"))
                .contains("AIR-MR-170");

        WALLET.send(RESEARCH_TOPIC, player, envelope("research.ResearchCompleted", "PlayerResearch", player, """
                {"playerId":"%s","researchId":"AIR-MR-170","track":"AIRCRAFT","level":1,"completedAt":"%s",\
                "effects":[{"kind":"AIRCRAFT_UNLOCK","ref":"MR-170","value":null},null,\
                {"kind":"SOMETHING_NEW","ref":"X","value":3}]}""".formatted(player, Instant.now())));
        await("MR-170 to be unlocked", () -> !lockedModel(player, "MR-170"));

        ResponseEntity<JsonNode> ordered = order(player, "MR-170", 150, 15, 0);
        assertThat(ordered.getStatusCode().value()).isEqualTo(202);
        assertThat(ordered.getBody().get("price").asLong()).isEqualTo(4_800_000);

        String other = UUID.randomUUID().toString();
        assertThat(lockedModel(other, "MR-170")).isTrue();
        assertThat(order(other, "MR-170", 150, 15, 0).getStatusCode().value()).isEqualTo(409);
        assertThat(lockedModel(player, "KS-40")).isFalse();
    }

    boolean lockedModel(String player, String modelId) {
        for (JsonNode model : get(player, "/api/fleet/models").getBody()) {
            if (modelId.equals(model.get("modelId").asText())) {
                return model.get("locked").asBoolean();
            }
        }
        throw new AssertionError("No model " + modelId);
    }

    @Test
    void paidPurchaseIsDeliveredAndPublished() throws Exception {
        String player = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> ordered = order(player, "KS-40", 30, 6, 0);

        assertThat(ordered.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String aircraftId = ordered.getBody().get("aircraftId").asText();
        assertThat(ordered.getBody().get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(ordered.getBody().get("price").asLong()).isEqualTo(1_200_000);

        JsonNode aircraft = awaitStatus(player, aircraftId, "IN_SERVICE");
        assertThat(aircraft.get("registration").asText()).matches("AM-[A-Z0-9]{4}");
        assertThat(aircraft.get("wearPercent").asInt()).isZero();
        assertThat(aircraft.get("ageBand").asInt()).isEqualTo(1);
        assertThat(aircraft.get("deliveredAt").isNull()).isFalse();
        assertThat(WALLET.cash(player)).isEqualTo(STARTING_CASH - 1_200_000);

        JsonNode debit = WALLET.commands(player).get(0);
        assertThat(debit.get("eventType").asText()).isEqualTo("wallet.DebitRequested");
        assertThat(debit.get("producer").asText()).isEqualTo("fleet-service");
        assertThat(debit.at("/payload/reason").asText()).isEqualTo("aircraft.purchase");
        assertThat(debit.at("/payload/amount").asLong()).isEqualTo(1_200_000);
        assertThat(debit.at("/payload/currency").asText()).isEqualTo("CASH");

        List<JsonNode> events = fleetEvents(player, 3);
        assertThat(events).extracting(e -> e.get("eventType").asText())
                .containsExactly("fleet.AircraftOrdered", "fleet.AircraftDeliveryScheduled", "fleet.AircraftDelivered");
        assertThat(events).allSatisfy(e -> {
            assertThat(e.get("eventVersion").asInt()).isEqualTo(1);
            assertThat(e.get("aggregateId").asText()).isEqualTo(player);
            assertThat(e.at("/payload/aircraftId").asText()).isEqualTo(aircraftId);
        });
        assertThat(events.get(0).at("/payload/requestId").asText()).isEqualTo(debit.at("/payload/requestId").asText());
        assertThat(events.get(1).at("/payload/registration").asText()).isEqualTo(aircraft.get("registration").asText());
        assertThat(events.get(1).at("/payload/deliveryDueAt").asText()).isNotBlank();
        JsonNode delivered = events.get(2).get("payload");
        assertThat(delivered.get("modelName").asText()).isEqualTo("Kestrel 40");
        assertThat(delivered.get("registration").asText()).isEqualTo(aircraft.get("registration").asText());
        assertThat(delivered.get("economy").asInt()).isEqualTo(30);
        assertThat(delivered.get("business").asInt()).isEqualTo(6);
        assertThat(delivered.get("first").asInt()).isZero();
    }

    @Test
    void rejectedPurchaseIsCancelled() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.setCash(player, 100);

        String aircraftId = order(player, "KS-40", 48, 0, 0).getBody().get("aircraftId").asText();

        JsonNode aircraft = awaitStatus(player, aircraftId, "CANCELLED");
        assertThat(aircraft.get("cancelReason").asText()).isEqualTo("wallet.insufficient_funds");
        assertThat(fleetEvents(player, 2).get(1).at("/payload/reason").asText()).isEqualTo("wallet.insufficient_funds");
    }

    @Test
    void routeReplicaAssignmentChecksAndRouteClosure() throws Exception {
        String player = UUID.randomUUID().toString();
        String aircraftId = order(player, "KS-40", 30, 6, 0).getBody().get("aircraftId").asText();
        awaitStatus(player, aircraftId, "IN_SERVICE");
        String route = UUID.randomUUID().toString();
        String longRoute = UUID.randomUUID().toString();

        // Unknown to the replica yet.
        assertThat(models(player, route).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        routeOpened(player, route, "LHR", "CDG", 344);
        routeOpened(player, longRoute, "DXB", "LHR", 5479);
        await("route replica", () -> models(player, route).getStatusCode() == HttpStatus.OK
                && models(player, longRoute).getStatusCode() == HttpStatus.OK);

        JsonNode fit = models(player, route).getBody();
        assertThat(fit.get(0).get("modelId").asText()).isEqualTo("KS-40");
        assertThat(fit.get(0).get("fits").asBoolean()).isTrue();
        assertThat(fit.get(0).get("maxWeeklyRotations").asInt()).isEqualTo(50);
        assertThat(models(player, longRoute).getBody().get(0).get("fits").asBoolean()).isFalse();
        ResponseEntity<JsonNode> tooFar = assign(player, aircraftId, longRoute, 1);
        assertThat(tooFar.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(tooFar.getBody().get("code").asText()).isEqualTo("fleet.out_of_range");
        ResponseEntity<JsonNode> tooOften = assign(player, aircraftId, route, 51);
        assertThat(tooOften.getBody().get("code").asText()).isEqualTo("fleet.weekly_hours_exceeded");

        ResponseEntity<JsonNode> assigned = assign(player, aircraftId, route, 49);
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assigned.getBody().at("/assignment/routeId").asText()).isEqualTo(route);
        ResponseEntity<JsonNode> cabinWhileAssigned = put(player, "/api/fleet/aircraft/" + aircraftId + "/cabin",
                Map.of("economy", 48, "business", 0, "first", 0));
        assertThat(cabinWhileAssigned.getBody().get("code").asText()).isEqualTo("fleet.aircraft_assigned");

        // A check is not needed on a new aircraft; after a game week of flying it is.
        assertThat(check(player, aircraftId, "A").getBody().get("code").asText()).isEqualTo("fleet.check_not_needed");
        clock.advance(Duration.ofMinutes(168));
        assertThat(aircraft(player, aircraftId).get("wearPercent").asInt()).isEqualTo(16);
        ResponseEntity<JsonNode> check = check(player, aircraftId, "A");
        assertThat(check.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(check.getBody().get("cost").asLong()).isEqualTo(18_000);
        await("check A done", () -> aircraft(player, aircraftId).get("pendingCheck").isNull());
        assertThat(aircraft(player, aircraftId).get("wearPercent").asInt()).isZero();

        // The player closes the route in Network: the aircraft is grounded.
        routeClosed(player, route);
        await("aircraft unassigned", () -> aircraft(player, aircraftId).get("assignment").isNull());
        assertThat(assign(player, aircraftId, route, 1).getBody().get("code").asText())
                .isEqualTo("fleet.route_not_active");
        routeClosed(player, route); // a redelivery changes nothing

        List<JsonNode> events = fleetEvents(player, 6);
        assertThat(events).extracting(e -> e.get("eventType").asText()).containsExactly(
                "fleet.AircraftOrdered", "fleet.AircraftDeliveryScheduled", "fleet.AircraftDelivered",
                "fleet.AircraftAssigned", "fleet.MaintenanceCheckCompleted", "fleet.AircraftUnassigned");
        assertThat(events.get(3).at("/payload/weeklyRotations").asInt()).isEqualTo(49);
        // ADR 0023, additive in v1: cabin, cruise speed, round trip and distance for Operations.
        JsonNode assignedPayload = events.get(3).get("payload");
        assertThat(assignedPayload.get("economy").asInt()).isEqualTo(30);
        assertThat(assignedPayload.get("business").asInt()).isEqualTo(6);
        assertThat(assignedPayload.get("first").asInt()).isZero();
        assertThat(assignedPayload.get("cruiseKmh").asInt()).isEqualTo(520);
        assertThat(assignedPayload.get("roundTripMinutes").asLong()).isEqualTo(200);
        assertThat(assignedPayload.get("distanceKm").asLong()).isEqualTo(344);
        assertThat(events.get(4).at("/payload/check").asText()).isEqualTo("A");
        assertThat(events.get(5).at("/payload/reason").asText()).isEqualTo("route_closed");
        assertThat(events.get(5).at("/payload/routeId").asText()).isEqualTo(route);
        assertThat(WALLET.commands(player)).extracting(c -> c.at("/payload/reason").asText())
                .containsExactly("aircraft.purchase", "aircraft.check_a");
    }

    @Test
    void simultaneousChecksForOneAircraftLeaveOnePending() throws Exception {
        String player = UUID.randomUUID().toString();
        String aircraftId = order(player, "KS-40", 30, 6, 0).getBody().get("aircraftId").asText();
        awaitStatus(player, aircraftId, "IN_SERVICE");
        String route = UUID.randomUUID().toString();
        routeOpened(player, route, "LHR", "CDG", 344);
        await("route replica", () -> assign(player, aircraftId, route, 49).getStatusCode() == HttpStatus.OK);
        clock.advance(Duration.ofMinutes(168));
        WALLET.silence(player); // checks stay pending

        for (int round = 0; round < 3; round++) {
            String type = round % 2 == 0 ? "A" : "D";
            List<HttpStatus> statuses = inParallel(List.<Callable<HttpStatus>>of(
                    () -> HttpStatus.valueOf(check(player, aircraftId, type).getStatusCode().value()),
                    () -> HttpStatus.valueOf(check(player, aircraftId, "D").getStatusCode().value()),
                    () -> HttpStatus.valueOf(check(player, aircraftId, "A").getStatusCode().value())));

            assertThat(statuses).filteredOn(s -> s == HttpStatus.ACCEPTED).hasSizeLessThanOrEqualTo(1);
            assertThat(statuses).filteredOn(s -> s == HttpStatus.CONFLICT).hasSizeGreaterThanOrEqualTo(2);
            assertThat(count("SELECT count(*) FROM fleet.aircraft_money_request WHERE state = 'PENDING' "
                    + "AND aircraft_id = CAST('" + aircraftId + "' AS uuid)")).isEqualTo(1);
        }
        assertThat(aircraft(player, aircraftId).get("pendingCheck").isNull()).isFalse();
    }

    @Test
    void unansweredPaymentTimesOutAndALateDebitIsRefundedOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.silence(player);
        String aircraftId = order(player, "KS-70", 76, 0, 0).getBody().get("aircraftId").asText();
        JsonNode debit = WALLET.awaitCommands(player, 1).get(0);
        String requestId = debit.at("/payload/requestId").asText();

        timeoutJob.run();
        assertThat(aircraft(player, aircraftId).get("status").asText()).isEqualTo("PENDING_PAYMENT");
        clock.advance(Duration.ofMinutes(11));
        timeoutJob.run();
        clock.reset();
        JsonNode cancelled = aircraft(player, aircraftId);
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("fleet.payment_timeout");

        WALLET.answer(player, "wallet.WalletDebited", requestId, 1_450_000, null);
        WALLET.answer(player, "wallet.WalletDebited", requestId, 1_450_000, null);
        WALLET.awaitCommands(player, 2);
        Thread.sleep(2_000); // give a wrong second refund time to show up
        List<JsonNode> commands = WALLET.commands(player);
        assertThat(commands).extracting(c -> c.get("eventType").asText())
                .containsExactly("wallet.DebitRequested", "wallet.CreditRequested");
        JsonNode refund = commands.get(1).get("payload");
        assertThat(refund.get("reason").asText()).isEqualTo("aircraft.refund");
        assertThat(refund.get("amount").asLong()).isEqualTo(1_450_000);
        assertThat(refund.get("requestId").asText()).isNotEqualTo(requestId);
        assertThat(fleetEvents(player, 2).get(1).at("/payload/reason").asText()).isEqualTo("fleet.payment_timeout");
        wornOutJob.run(); // nothing assigned: harmless
    }

    // --- multi-replica coordination (ADR 0019) ----------------------------------------------------

    @Test
    void theConnectionHasTheLockAndStatementTimeouts() {
        String settings = tx.execute(s -> String.valueOf(entityManager.createNativeQuery(
                "SELECT current_setting('lock_timeout') || ',' || current_setting('statement_timeout') || ','"
                        + " || current_setting('idle_in_transaction_session_timeout')").getSingleResult()));
        assertThat(settings).isEqualTo("5s,30s,30s");
    }

    @Test
    void theTimeoutClaimSkipsAnAircraftThatAnotherTransactionHolds() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.silence(player);
        String held = order(player, "KS-40", 30, 6, 0).getBody().get("aircraftId").asText();
        String free = order(player, "KS-40", 30, 6, 0).getBody().get("aircraftId").asText();
        WALLET.awaitCommands(player, 2);

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        java.util.concurrent.CompletableFuture<Void> holder = java.util.concurrent.CompletableFuture.runAsync(() ->
                tx.executeWithoutResult(s -> {
                    entityManager.createNativeQuery(
                                    "SELECT 1 FROM fleet.aircraft WHERE aircraft_id = CAST(:id AS uuid) FOR UPDATE")
                            .setParameter("id", held).getResultList();
                    locked.countDown();
                    try {
                        done.await(20, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
        assertThat(locked.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        clock.advance(Duration.ofMinutes(11));
        try {
            long started = System.nanoTime();
            drainTimeouts();
            assertThat(Duration.ofNanos(System.nanoTime() - started)).as("never waits on the held row")
                    .isLessThan(Duration.ofSeconds(4));
            assertThat(aircraft(player, free).get("status").asText()).isEqualTo("CANCELLED");
            assertThat(aircraft(player, held).get("status").asText()).isEqualTo("PENDING_PAYMENT");
        } finally {
            done.countDown();
            holder.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        drainTimeouts();
        assertThat(aircraft(player, held).get("status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void concurrentTimeoutRunsExpireEachRequestExactlyOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.silence(player);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(order(player, "KS-40", 30, 6, 0).getBody().get("aircraftId").asText());
        }
        WALLET.awaitCommands(player, 3);
        clock.advance(Duration.ofMinutes(11));

        List<Callable<Integer>> runs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            runs.add(() -> {
                timeoutJob.run(); // leased: at most one at a time
                return expireOverduePayment.expireOverdueBatch(25).expired(); // as if a lease had expired
            });
        }
        inParallel(runs);
        drainTimeouts();

        ids.forEach(id -> assertThat(aircraft(player, id).get("status").asText()).isEqualTo("CANCELLED"));
        assertThat(fleetEvents(player, 6)).extracting(e -> e.get("eventType").asText())
                .filteredOn("fleet.AircraftOrderCancelled"::equals).hasSize(3);
    }

    @Test
    void openingAndClosingANewRouteConcurrentlyNeverCollidesOnTheFirstInsert() throws Exception {
        for (int round = 0; round < 10; round++) {
            com.airlinemanager.fleet.domain.model.RouteId route =
                    new com.airlinemanager.fleet.domain.model.RouteId(UUID.randomUUID());
            com.airlinemanager.fleet.domain.model.PlayerId player =
                    new com.airlinemanager.fleet.domain.model.PlayerId(UUID.randomUUID());
            inParallel(List.<Callable<Object>>of(
                    () -> replicateRoutes.routeOpened(new com.airlinemanager.fleet.application.port.in.RouteOpenedFact(
                            UUID.randomUUID(), route, player, new com.airlinemanager.fleet.domain.model.Iata("LHR"),
                            new com.airlinemanager.fleet.domain.model.Iata("CDG"), 344)),
                    () -> replicateRoutes.routeClosed(new com.airlinemanager.fleet.application.port.in.RouteClosedFact(
                            UUID.randomUUID(), route, player))));
            assertThat(count("SELECT count(*) FROM fleet.route_replica WHERE status = 'CLOSED' AND route_id = CAST('"
                    + route.value() + "' AS uuid)")).isEqualTo(1);
        }
    }

    private void drainTimeouts() {
        while (expireOverduePayment.expireOverdueBatch(25).claimed() == 25) {
            // next batch
        }
    }

    @Test
    void errorsOwnershipAndDeadLetters() throws Exception {
        String player = UUID.randomUUID().toString();
        assertThat(order(player, "ZZ-99", 1, 0, 0).getBody().get("code").asText()).isEqualTo("fleet.model_not_found");
        assertThat(order(player, "KS-40", 49, 0, 0).getBody().get("code").asText()).isEqualTo("fleet.invalid_cabin");
        String aircraftId = order(player, "KS-40", 48, 0, 0).getBody().get("aircraftId").asText();
        String stranger = UUID.randomUUID().toString();
        assertThat(get(stranger, "/api/fleet/aircraft/" + aircraftId).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/fleet/aircraft").getBody()).isEmpty();
        assertThat(get(player, "/api/fleet/models").getBody()).hasSize(15);

        String badKey = "bad-" + UUID.randomUUID();
        WALLET.send(ROUTE_TOPIC, badKey, "this is not json");
        List<ConsumerRecord<String, String>> dead = readTopic(ROUTE_DLT, Duration.ofSeconds(10),
                r -> badKey.equals(r.key()));
        assertThat(dead).hasSize(1);
    }

    @Test
    void everythingLivesInTheFleetSchema() {
        assertThat(count("SELECT count(*) FROM pg_tables WHERE schemaname = 'public' AND tablename = 'aircraft'"))
                .isZero();
        assertThat(count("SELECT count(*) FROM fleet.aircraft_model")).isEqualTo(15);
    }

    /**
     * ADR 0021: a reschedule and an assignment of one aircraft take the same aircraft row lock first,
     * so they run one after the other. First deterministically (a held row lock makes the reschedule
     * wait), then as a race: every request succeeds, and the stored week, the derived rotation count
     * and the last published {@code AircraftAssigned} agree.
     */
    @Test
    void aRescheduleAndAnAssignmentOfOneAircraftSerialiseOnTheRowLock() throws Exception {
        String player = UUID.randomUUID().toString();
        String aircraftId = order(player, "KS-40", 30, 6, 0).getBody().get("aircraftId").asText();
        awaitStatus(player, aircraftId, "IN_SERVICE");
        String route = UUID.randomUUID().toString();
        routeOpened(player, route, "LHR", "CDG", 344); // KS-40: 200-minute blocks
        await("route replica", () -> assign(player, aircraftId, route, 1).getStatusCode() == HttpStatus.OK);

        ResponseEntity<JsonNode> scheduled = schedule(player, aircraftId, route, List.of(9000, 0, 1440));
        assertThat(scheduled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(scheduled.getBody().get("departures").toString()).isEqualTo("[0,1440,9000]");
        assertThat(scheduled.getBody().get("roundTripMinutes").asLong()).isEqualTo(200);
        assertThat(scheduled.getBody().get("utilisation").decimalValue()).isEqualByComparingTo("0.0595");
        assertThat(scheduled.getBody().at("/assignment/weeklyRotations").asInt()).isEqualTo(3);
        assertThat(aircraft(player, aircraftId).get("departures").toString()).isEqualTo("[0,1440,9000]");
        ResponseEntity<JsonNode> overlap = schedule(player, aircraftId, route, List.of(0, 10_000));
        assertThat(overlap.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(overlap.getBody().get("code").asText()).isEqualTo("fleet.schedule_overlap");
        assertThat(schedule(player, aircraftId, route, List.of()).getBody().get("code").asText())
                .isEqualTo("fleet.invalid_schedule");

        // 1. A transaction holds the aircraft row: the reschedule waits for it (lock_timeout is 5 s).
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        java.util.concurrent.CompletableFuture<Void> holder = java.util.concurrent.CompletableFuture.runAsync(() ->
                tx.executeWithoutResult(s -> {
                    entityManager.createNativeQuery(
                                    "SELECT 1 FROM fleet.aircraft WHERE aircraft_id = CAST(:id AS uuid) FOR UPDATE")
                            .setParameter("id", aircraftId).getResultList();
                    locked.countDown();
                    try {
                        release.await(20, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
        assertThat(locked.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        java.util.concurrent.CompletableFuture<ResponseEntity<JsonNode>> waiting =
                java.util.concurrent.CompletableFuture.supplyAsync(() ->
                        schedule(player, aircraftId, route, List.of(100, 5000)));
        try {
            Thread.sleep(1_500);
            assertThat(waiting).as("blocked on the aircraft row lock").isNotDone();
        } finally {
            release.countDown();
            holder.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(waiting.get(10, java.util.concurrent.TimeUnit.SECONDS).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(storedDepartures(aircraftId)).isEqualTo("100,5000");

        // 2. Race them: both always succeed, one after the other; the outcome is one whole week.
        for (int round = 0; round < 5; round++) {
            List<HttpStatus> statuses = inParallel(List.<Callable<HttpStatus>>of(
                    () -> HttpStatus.valueOf(schedule(player, aircraftId, route, List.of(300, 4000, 8000))
                            .getStatusCode().value()),
                    () -> HttpStatus.valueOf(assign(player, aircraftId, route, 2).getStatusCode().value())));
            assertThat(statuses).containsOnly(HttpStatus.OK);
            String week = storedDepartures(aircraftId);
            assertThat(week).isIn("300,4000,8000", "0,200");
            assertThat(count("SELECT weekly_rotations FROM fleet.aircraft WHERE aircraft_id = CAST('" + aircraftId
                    + "' AS uuid)")).isEqualTo(week.split(",").length);
            assertThat(lastAssignedDepartures(aircraftId)).isEqualTo(week);
        }

        // Home's unassigned count stays right: every AircraftAssigned after the first follows an
        // AircraftUnassigned of the same aircraft.
        List<String> types = tx.execute(s -> entityManager.createNativeQuery("SELECT event_type FROM"
                        + " fleet.outbox_event WHERE payload->>'aircraftId' = :id AND event_type IN"
                        + " ('fleet.AircraftAssigned', 'fleet.AircraftUnassigned') ORDER BY occurred_at, id")
                .setParameter("id", aircraftId).getResultList().stream().map(String::valueOf).toList());
        assertThat(types.get(0)).isEqualTo("fleet.AircraftAssigned");
        for (int i = 1; i < types.size(); i += 2) {
            assertThat(types.subList(i, i + 2)).containsExactly("fleet.AircraftUnassigned", "fleet.AircraftAssigned");
        }
    }

    /** Sorted minutes, comma-separated. */
    String storedDepartures(String aircraftId) {
        return tx.execute(s -> String.valueOf(entityManager.createNativeQuery("SELECT string_agg(CAST(minute_of_week"
                        + " AS TEXT), ',' ORDER BY minute_of_week) FROM fleet.scheduled_departure"
                        + " WHERE aircraft_id = CAST(:id AS uuid)")
                .setParameter("id", aircraftId).getSingleResult()));
    }

    /** The departures of the newest {@code AircraftAssigned} in the outbox, comma-separated. */
    String lastAssignedDepartures(String aircraftId) {
        return tx.execute(s -> String.valueOf(entityManager.createNativeQuery("SELECT string_agg(d, ',' ORDER BY"
                        + " CAST(d AS INT)) FROM (SELECT payload FROM fleet.outbox_event WHERE event_type ="
                        + " 'fleet.AircraftAssigned' AND payload->>'aircraftId' = :id ORDER BY occurred_at DESC, id"
                        + " LIMIT 1) e, jsonb_array_elements_text(e.payload->'departures') d")
                .setParameter("id", aircraftId).getSingleResult()));
    }

    // --- HTTP helpers ----------------------------------------------------------------------------

    static String token(String subject) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer(ISSUER)
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    HttpHeaders auth(String player) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(player));
        return headers;
    }

    ResponseEntity<JsonNode> order(String player, String model, int economy, int business, int first) {
        return http.exchange("/api/fleet/aircraft", HttpMethod.POST, new HttpEntity<>(
                Map.of("modelId", model, "economy", economy, "business", business, "first", first), auth(player)),
                JsonNode.class);
    }

    ResponseEntity<JsonNode> models(String player, String routeId) {
        return get(player, "/api/fleet/models?routeId=" + routeId);
    }

    ResponseEntity<JsonNode> assign(String player, String aircraftId, String routeId, int rotations) {
        return put(player, "/api/fleet/aircraft/" + aircraftId + "/assignment",
                Map.of("routeId", routeId, "weeklyRotations", rotations));
    }

    ResponseEntity<JsonNode> schedule(String player, String aircraftId, String routeId, List<Integer> departures) {
        return put(player, "/api/fleet/aircraft/" + aircraftId + "/schedule",
                Map.of("routeId", routeId, "departures", departures));
    }

    ResponseEntity<JsonNode> check(String player, String aircraftId, String type) {
        return http.exchange("/api/fleet/aircraft/" + aircraftId + "/checks", HttpMethod.POST,
                new HttpEntity<>(Map.of("type", type), auth(player)), JsonNode.class);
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
            if ("IN_SERVICE".equals(status)) {
                deliveryJob.run(); // scheduling is off; delivery takes one second here
            }
            last[0] = aircraft(player, aircraftId);
            return status.equals(last[0].get("status").asText());
        });
        return last[0];
    }

    long count(String sql) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }

    static void await(String what, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Timed out waiting for " + what);
    }

    // --- Kafka helpers ---------------------------------------------------------------------------

    static String envelope(String type, String aggregateType, String aggregateId, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"%s","aggregateId":"%s",
                 "occurredAt":"%s","producer":"test","payload":%s}"""
                .formatted(UUID.randomUUID(), type, aggregateType, aggregateId, Instant.now(), payload);
    }

    /** As network-service publishes it. */
    static void routeOpened(String player, String routeId, String from, String to, long distanceKm) {
        WALLET.send(ROUTE_TOPIC, player, envelope("network.RouteOpened", "Route", player, """
                {"routeId":"%s","playerId":"%s","from":"%s","to":"%s","fromLat":0,"fromLon":0,"toLat":0,"toLon":0,
                 "distanceKm":%d}""".formatted(routeId, player, from, to, distanceKm)));
    }

    static void routeClosed(String player, String routeId) {
        WALLET.send(ROUTE_TOPIC, player, envelope("network.RouteClosed", "Route", player,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(routeId, player)));
    }

    List<JsonNode> fleetEvents(String player, int expected) throws InterruptedException {
        List<JsonNode> events = new ArrayList<>();
        await(expected + " fleet events of " + player, () -> {
            events.clear();
            readTopic(FLEET_TOPIC, Duration.ofSeconds(2), r -> player.equals(r.key()))
                    .forEach(r -> events.add(json(r.value())));
            return events.size() >= expected;
        });
        assertThat(events).hasSize(expected);
        return events;
    }

    static List<ConsumerRecord<String, String>> readTopic(String topic, Duration wait,
                                                          Predicate<ConsumerRecord<String, String>> filter) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(topic));
            List<ConsumerRecord<String, String>> matches = new ArrayList<>();
            long deadline = System.currentTimeMillis() + wait.toMillis();
            while (System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                    if (filter.test(r)) {
                        matches.add(r);
                    }
                });
            }
            return matches;
        }
    }

    static JsonNode json(String value) {
        try {
            return MAPPER.readTree(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Runs every task on its own thread, all released at once, and returns their results. */
    static <T> List<T> inParallel(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    // --- fakes -------------------------------------------------------------------------------------

    /** world-service with the additive runwayCategory; requires a bearer token like the real one. */
    static HttpServer startWorld() {
        Map<String, Integer> categories = Map.of("DXB", 10, "LHR", 9, "CDG", 10, "JFK", 10);
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/world/airports/", exchange -> {
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                String iata = exchange.getRequestURI().getPath().replaceAll(".*/", "");
                Integer category = categories.get(iata);
                int status = auth == null || !auth.startsWith("Bearer ") ? 401 : category == null ? 404 : 200;
                String body = status == 200
                        ? "{\"iata\":\"%s\",\"name\":\"x\",\"runwayMeters\":3900,\"runwayCategory\":%d}"
                                .formatted(iata, category)
                        : "{}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.setExecutor(Executors.newFixedThreadPool(4));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Plays wallet-service: reads {@code wallet.wallet.commands.v1} and answers debits on
     * {@code wallet.wallet.events.v1} (debited or rejected by balance). Silenced players get no answer.
     * Also the test's producer for other topics.
     */
    static class FakeWallet implements Runnable {
        private final Map<String, Long> cash = new ConcurrentHashMap<>();
        private final Set<String> silent = ConcurrentHashMap.newKeySet();
        private final Map<String, List<JsonNode>> commands = new ConcurrentHashMap<>();
        private volatile KafkaProducer<String, String> producer;
        private volatile String bootstrap;
        private volatile boolean running;
        private Thread thread;

        synchronized void startOnce(String bootstrapServers) {
            if (thread != null) {
                return;
            }
            bootstrap = bootstrapServers;
            producer = new KafkaProducer<>(Map.of(
                    ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                    ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                    ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class));
            running = true;
            thread = new Thread(this, "fake-wallet");
            thread.setDaemon(true);
            thread.start();
        }

        synchronized void stop() {
            running = false;
            if (producer != null) {
                producer.close(Duration.ofSeconds(2));
            }
        }

        void setCash(String player, long amount) { cash.put(player, amount); }
        long cash(String player) { return cash.getOrDefault(player, STARTING_CASH); }
        void silence(String player) { silent.add(player); }

        List<JsonNode> commands(String player) {
            return List.copyOf(commands.getOrDefault(player, List.of()));
        }

        List<JsonNode> awaitCommands(String player, int count) throws InterruptedException {
            await(count + " wallet commands of " + player, () -> commands(player).size() >= count);
            return commands(player);
        }

        @Override
        public void run() {
            try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                    ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
                    ConsumerConfig.GROUP_ID_CONFIG, "fake-wallet",
                    ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                    ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                    ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
                consumer.subscribe(List.of(WALLET_COMMANDS));
                while (running) {
                    for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                        handle(json(record.value()));
                    }
                }
            }
        }

        private void handle(JsonNode command) {
            JsonNode p = command.get("payload");
            String player = p.get("playerId").asText();
            commands.computeIfAbsent(player, k -> new CopyOnWriteArrayList<>()).add(command);
            if ("wallet.CreditRequested".equals(command.get("eventType").asText())) {
                // Credits (refunds, sales) cannot fail; fleet does not wait for an answer.
                cash.put(player, cash(player) + p.get("amount").asLong());
                return;
            }
            if (!"wallet.DebitRequested".equals(command.get("eventType").asText()) || silent.contains(player)) {
                return;
            }
            long amount = p.get("amount").asLong();
            String requestId = p.get("requestId").asText();
            if (cash(player) >= amount) {
                cash.put(player, cash(player) - amount);
                answer(player, "wallet.WalletDebited", requestId, amount, null);
            } else {
                answer(player, "wallet.WalletDebitRejected", requestId, amount, "wallet.insufficient_funds");
            }
        }

        /** An answer in wallet-service's published language (ADR 0006). */
        void answer(String player, String type, String requestId, long amount, String rejectionCode) {
            String payload = """
                    {"playerId":"%s","requestId":"%s","currency":"CASH","amount":%d,"reason":"aircraft.purchase",
                     "balances":{"CASH":%d,"CREDITS":100,"PRESTIGE":0,"RESEARCH_POINTS":0}%s}"""
                    .formatted(player, requestId, amount, cash(player),
                            rejectionCode == null ? "" : ",\"rejectionCode\":\"" + rejectionCode + "\"");
            send(WALLET_EVENTS, player, envelope(type, "Wallet", player, payload));
        }

        void send(String topic, String key, String value) {
            try {
                producer.send(new ProducerRecord<>(topic, key, value)).get();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** The system clock plus an offset the test can move. */
    static class OffsetClock extends Clock {
        private volatile Duration offset = Duration.ZERO;

        void advance(Duration by) { offset = offset.plus(by); }
        void reset() { offset = Duration.ZERO; }

        @Override
        public Instant instant() { return Instant.now().plus(offset); }

        @Override
        public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override
        public Clock withZone(ZoneId zone) { return this; }
    }
}
