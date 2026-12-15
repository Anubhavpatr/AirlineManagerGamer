package com.airlinemanager.staff;

import com.airlinemanager.staff.application.port.in.PayPayrollUseCase;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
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
import org.flywaydb.core.Flyway;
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
import org.testcontainers.kafka.KafkaContainer;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 10 brief, "Tests CI must run" (Testcontainers): staff through Kafka from network, fleet and wallet (jobs,
 * the hiring saga, removals); two payroll runs over the same players pay each player-day once; the V1 schema.
 * Real Postgres and Kafka; the jobs' schedules are off (the tests run the use case by hand, concurrently). Game
 * time: the world starts once at speed 1 on Monday 2031-01-06; {@link OffsetClock} moves it.
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + StaffIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.staff.scheduling.enabled=false"
})
class StaffIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String HUB_EVENTS = "network.hub.events.v1";
    static final String ROUTE_EVENTS = "network.route.events.v1";
    static final String AIRCRAFT_EVENTS = "fleet.aircraft.events.v1";
    static final String WORLD_EVENTS = "world.world.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String RESEARCH_EVENTS = "research.research.events.v1";
    static final String WORKFORCE_EVENTS = "staff.workforce.events.v1";
    static final Instant GAME_EPOCH = Instant.parse("2031-01-06T00:00:00Z");
    static final LocalDate MONDAY = LocalDate.parse("2031-01-06");

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");
    static KafkaProducer<String, String> producer;
    static volatile boolean worldStarted;

    static {
        POSTGRES.start();
        KAFKA.start();
        producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class));
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=staff");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        OffsetClock testClock() {
            return new OffsetClock();
        }

        @Bean NewTopic hubEvents() { return topic(HUB_EVENTS, 3); }
        @Bean NewTopic routeEvents() { return topic(ROUTE_EVENTS, 3); }
        @Bean NewTopic aircraftEvents() { return topic(AIRCRAFT_EVENTS, 3); }
        @Bean NewTopic worldEvents() { return topic(WORLD_EVENTS, 1); }
        @Bean NewTopic walletEvents() { return topic(WALLET_EVENTS, 3); }
        @Bean NewTopic researchEvents() { return topic(RESEARCH_EVENTS, 3); }
        @Bean NewTopic walletCommands() { return topic(WALLET_COMMANDS, 3); }

        static NewTopic topic(String name, int partitions) {
            return TopicBuilder.name(name).partitions(partitions).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OffsetClock clock;
    @Autowired PayPayrollUseCase payroll;

    static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeEach
    void startTheWorldOnce() throws InterruptedException {
        if (worldStarted) {
            return;
        }
        Instant now = Instant.now();
        send(WORLD_EVENTS, "world-1", envelope("world.GameWorldStarted", "world-1", now, """
                {"worldId":"world-1","gameEpoch":"%s","startedAt":"%s","speed":1}"""
                .formatted(GAME_EPOCH, now.minus(Duration.ofMinutes(1)))));
        await("the game clock to be cached", () -> count("SELECT count(*) FROM staff.game_clock") == 1);
        worldStarted = true;
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void staffThroughKafkaFromNetworkFleetAndWallet() throws InterruptedException {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        String aircraft = UUID.randomUUID().toString();
        send(HUB_EVENTS, player, envelope("network.HubOpened", player, Instant.now(), """
                {"hubId":"%s","playerId":"%s","iata":"DXB","latitude":25.25,"longitude":55.36,"runwayCategory":4,
                 "free":true,"price":0}""".formatted(UUID.randomUUID(), player)));
        send(ROUTE_EVENTS, player, envelope("network.RouteOpened", player, Instant.now(), """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","fromLat":25.25,"fromLon":55.36,
                 "toLat":51.47,"toLon":-0.45,"distanceKm":5500,"hubId":"h"}""".formatted(route, player)));
        send(AIRCRAFT_EVENTS, player, envelope("fleet.AircraftDelivered", player, Instant.now(), """
                {"aircraftId":"%s","playerId":"%s","modelId":"A320","modelName":"A320","registration":"A6-AAA",
                 "economy":150,"business":12,"first":0}""".formatted(aircraft, player)));
        // 25 + (6 + 3) + (3 + ceil(174 / 30)) = 25 + 9 + 9 = 43 jobs
        JsonNode staff = awaitBody(player, "/api/staff", "43 jobs", b -> b.path("jobs").asInt() == 43);
        assertThat(staff.path("agencyWorkers").asInt()).isEqualTo(43);
        assertThat(staff.path("dailyPayroll").asLong()).isEqualTo(43 * 120);
        assertThat(staff.path("byAsset").path("hubs").asInt()).isEqualTo(25);
        assertThat(staff.path("byAsset").path("routes").asInt()).isEqualTo(9);
        assertThat(staff.path("byAsset").path("aircraft").asInt()).isEqualTo(9);
        assertThat(staff.path("pendingHiring").isNull()).isTrue();
        JsonNode changed = events(WORKFORCE_EVENTS, player, "staff.WorkforceChanged", 3).getLast();
        assertThat(changed.path("eventVersion").asInt()).isEqualTo(1);
        assertThat(changed.path("payload").path("dailyPayroll").asLong()).isEqualTo(43 * 120);
        assertThat(changed.path("payload").path("changedAt").asText()).isNotBlank();

        ResponseEntity<JsonNode> accepted = post(player, "/api/staff/hiring", Map.of("workers", 10));
        assertThat(accepted.getStatusCode().value()).isEqualTo(202);
        String requestId = accepted.getBody().path("requestId").asText();
        assertThat(accepted.getBody().path("cost").asLong()).isEqualTo(3_000);
        assertThat(post(player, "/api/staff/hiring", Map.of("workers", 1)).getBody().path("code").asText())
                .isEqualTo("staff.hiring_pending");
        JsonNode debit = events(WALLET_COMMANDS, player, "wallet.DebitRequested", 1).get(0);
        assertThat(debit.path("payload").path("requestId").asText()).isEqualTo(requestId);
        assertThat(debit.path("payload").path("reason").asText()).isEqualTo("staff.hiring");
        assertThat(debit.path("payload").path("currency").asText()).isEqualTo("CASH");
        assertThat(debit.path("payload").path("amount").asLong()).isEqualTo(3_000);

        send(WALLET_EVENTS, player, envelope("wallet.WalletDebited", player, Instant.now(), """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":3000,"reason":"staff.hiring",
                 "balances":{"CASH":1000}}""".formatted(player, requestId)));
        awaitBody(player, "/api/staff/hiring/" + requestId, "the hiring",
                b -> "HIRED".equals(b.path("status").asText()));
        staff = get(player, "/api/staff").getBody();
        assertThat(staff.path("permanentWorkers").asInt()).isEqualTo(10);
        assertThat(staff.path("agencyWorkers").asInt()).isEqualTo(33);
        assertThat(staff.path("dailyPayroll").asLong()).isEqualTo(33 * 120 + 10 * 60);

        send(ROUTE_EVENTS, player, envelope("network.RouteClosed", player, Instant.now(),
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(route, player)));
        send(AIRCRAFT_EVENTS, player, envelope("fleet.AircraftSold", player, Instant.now(), """
                {"aircraftId":"%s","playerId":"%s","modelId":"A320","registration":"A6-AAA","value":1,
                 "requestId":"%s"}""".formatted(aircraft, player, UUID.randomUUID())));
        staff = awaitBody(player, "/api/staff", "25 jobs", b -> b.path("jobs").asInt() == 25);
        assertThat(staff.path("permanentWorkers").asInt()).isEqualTo(10);
        assertThat(staff.path("agencyWorkers").asInt()).isEqualTo(15);
        assertThat(post(player, "/api/staff/retirement", Map.of("workers", 1)).getBody().path("code").asText())
                .isEqualTo("staff.not_enough_idle_workers");
    }

    @Test
    void twoPayrollRunsPayEachPlayerDayOnce() throws Exception {
        List<String> players = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            String player = UUID.randomUUID().toString();
            players.add(player);
            send(HUB_EVENTS, player, envelope("network.HubOpened", player, Instant.now(),
                    "{\"hubId\":\"%s\",\"playerId\":\"%s\"}".formatted(UUID.randomUUID(), player)));
        }
        String in = "('" + String.join("','", players) + "')";
        await("30 payroll cursors", () -> count("SELECT count(*) FROM staff.payroll_cursor WHERE player_id IN " + in)
                == 30);
        clock.advance(Duration.ofDays(1)); // Monday has ended
        LocalDate last = payroll.lastCompleteGameDay().orElseThrow();
        assertThat(last).isEqualTo(MONDAY);

        Callable<Object> run = () -> {
            PlayerId after = null;
            List<PlayerId> claimed;
            do {
                claimed = payroll.claimDue(after, last, PayPayrollUseCase.MAX_BATCH);
                for (PlayerId p : claimed) {
                    payroll.payNext(p, last);
                    after = p;
                }
            } while (claimed.size() == PayPayrollUseCase.MAX_BATCH);
            return null;
        };
        inParallel(List.of(run, run, run, run));
        inParallel(List.of(run, run)); // a second pass picks up players skipped while locked elsewhere

        assertThat(count("SELECT count(*) FROM staff.payroll_day WHERE player_id IN " + in)).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM staff.payroll_day WHERE player_id IN " + in
                + " AND game_day = '2031-01-06' AND amount = 3000")).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM staff.outbox_event WHERE event_type = 'wallet.DebitRequested'"
                + " AND payload->>'reason' = 'staff.payroll' AND payload->>'playerId' IN " + in)).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM staff.payroll_cursor WHERE player_id IN " + in
                + " AND last_paid_game_day = '2031-01-06'")).isEqualTo(30);

        String first = players.get(0);
        String request = tx.execute(s -> entityManager.createNativeQuery(
                "SELECT CAST(request_id AS text) FROM staff.payroll_day WHERE player_id = '" + first + "'")
                .getSingleResult()).toString();
        send(WALLET_EVENTS, first, envelope("wallet.WalletDebitRejected", first, Instant.now(), """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":3000,"reason":"staff.payroll",
                 "balances":{"CASH":0},"rejectionCode":"wallet.insufficient_funds"}""".formatted(first, request)));
        await("the refused day carried", () -> count("SELECT count(*) FROM staff.payroll_cursor WHERE player_id = '"
                + first + "' AND carried_unpaid = 3000") == 1);
    }

    @Test
    void theMigrationIsTheOnlyOne() {
        Flyway flyway = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()).schemas("staff").load();
        // The row "<< Flyway Schema Creation >>" is listed too and has no version.
        assertThat(flyway.info().applied()).filteredOn(m -> m.getVersion() != null)
                .extracting(m -> m.getVersion().getVersion()).containsExactly("1", "2", "3");
        for (String table : List.of("workforce", "hiring_request", "staffed_asset", "payroll_cursor", "payroll_day",
                "game_clock", "outbox_event", "processed_event", "job_lease", "training_request", "research_perk")) {
            assertThat(count("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'staff'"
                    + " AND table_name = '" + table + "'")).as(table).isEqualTo(1);
        }
    }

    // --- round 12 (brief T-c to T-e): training through the wallet, the timeout claim ------------------------

    @Autowired com.airlinemanager.staff.application.port.in.TimeOutTrainingsUseCase trainingTimeouts;

    /** A hub (25 jobs) and 10 recruits hired through the wallet. */
    String tenRecruits() throws InterruptedException {
        String player = UUID.randomUUID().toString();
        send(HUB_EVENTS, player, envelope("network.HubOpened", player, Instant.now(),
                "{\"hubId\":\"%s\",\"playerId\":\"%s\"}".formatted(UUID.randomUUID(), player)));
        awaitBody(player, "/api/staff", "25 jobs", b -> b.path("jobs").asInt() == 25);
        String hiring = post(player, "/api/staff/hiring", Map.of("workers", 10)).getBody().path("requestId").asText();
        debited(player, hiring, 3_000, "staff.hiring");
        awaitBody(player, "/api/staff/hiring/" + hiring, "the hiring", b -> "HIRED".equals(b.path("status").asText()));
        return player;
    }

    static void debited(String player, String requestId, long amount, String reason) {
        send(WALLET_EVENTS, player, envelope("wallet.WalletDebited", player, Instant.now(), """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":%d,"reason":"%s",
                 "balances":{"CASH":1000}}""".formatted(player, requestId, amount, reason)));
    }

    @Test
    void trainingThroughTheWalletMovesTheLevelsAndPublishesThePoints() throws InterruptedException {
        String player = tenRecruits();
        JsonNode staff = get(player, "/api/staff").getBody();
        assertThat(staff.path("levels").path("recruits").asInt()).isEqualTo(10);
        assertThat(staff.path("training").path("areas").size()).isEqualTo(4);

        ResponseEntity<JsonNode> accepted = post(player, "/api/staff/training",
                Map.of("area", "GROUND", "step", "ENTRY", "workers", 10));
        assertThat(accepted.getStatusCode().value()).isEqualTo(202);
        String training = accepted.getBody().path("requestId").asText();
        assertThat(accepted.getBody().path("cost").asLong()).isEqualTo(4_000);
        assertThat(accepted.getBody().path("trained").isNull()).isTrue();
        assertThat(post(player, "/api/staff/training", Map.of("area", "GROUND", "step", "ENTRY", "workers", 1))
                .getBody().path("code").asText()).isEqualTo("staff.training_pending");
        JsonNode debit = events(WALLET_COMMANDS, player, "wallet.DebitRequested", 2).getLast();
        assertThat(debit.path("payload").path("requestId").asText()).isEqualTo(training);
        assertThat(debit.path("payload").path("reason").asText()).isEqualTo("staff.training");
        assertThat(count("SELECT count(*) FROM staff.training_request WHERE player_id = '" + player
                + "' AND status = 'PAYMENT_PENDING'")).isEqualTo(1);

        debited(player, training, 4_000, "staff.training");
        JsonNode done = awaitBody(player, "/api/staff/training/" + training, "the training",
                b -> "TRAINED".equals(b.path("status").asText()));
        assertThat(done.path("trained").asInt()).isEqualTo(10);
        staff = get(player, "/api/staff").getBody();
        assertThat(staff.path("levels").path("entry").path("GROUND").asInt()).isEqualTo(10);
        assertThat(staff.path("training").path("areas").get(0).path("gauges").get(0).path("units").asInt())
                .isEqualTo(10);
        assertThat(staff.path("dailyPayroll").asLong()).isEqualTo(15 * 120 + 10 * 70);
        assertThat(post(player, "/api/staff/training", Map.of("area", "GROUND", "step", "ENTRY", "workers", 11))
                .getBody().path("code").asText()).isEqualTo("staff.not_enough_trainable_workers");
        // the stored row adds up after a reload (the V2 CHECK held on the update)
        assertThat(count("SELECT count(*) FROM staff.workforce WHERE player_id = '" + player
                + "' AND recruits = 0 AND entry_ground = 10 AND permanent_workers = 10")).isEqualTo(1);
    }

    @Test
    void aFullGaugePublishesTrainingPointsChanged() throws InterruptedException {
        String player = UUID.randomUUID().toString();
        send(HUB_EVENTS, player, envelope("network.HubOpened", player, Instant.now(),
                "{\"hubId\":\"%s\",\"playerId\":\"%s\"}".formatted(UUID.randomUUID(), player)));
        send(HUB_EVENTS, player, envelope("network.HubOpened", player, Instant.now(),
                "{\"hubId\":\"%s\",\"playerId\":\"%s\"}".formatted(UUID.randomUUID(), player)));
        awaitBody(player, "/api/staff", "50 jobs", b -> b.path("jobs").asInt() == 50);
        String hiring = post(player, "/api/staff/hiring", Map.of("workers", 40)).getBody().path("requestId").asText();
        debited(player, hiring, 12_000, "staff.hiring");
        awaitBody(player, "/api/staff/hiring/" + hiring, "the hiring", b -> "HIRED".equals(b.path("status").asText()));
        String training = post(player, "/api/staff/training", Map.of("area", "TECHNICAL", "step", "ENTRY",
                "workers", 40)).getBody().path("requestId").asText();
        debited(player, training, 16_000, "staff.training");
        JsonNode points = events(WORKFORCE_EVENTS, player, "staff.TrainingPointsChanged", 1).get(0);
        assertThat(points.path("eventVersion").asInt()).isEqualTo(1);
        assertThat(points.path("payload").path("points").path("SAFETY").asInt()).isEqualTo(10);
        assertThat(points.path("payload").path("points").size()).isEqualTo(6);
        assertThat(points.path("payload").path("changedAt").asText()).isNotBlank();
    }

    @Test
    void twoTimeoutRunsTimeOutEachTrainingOnceAndALateDebitIsRefunded() throws Exception {
        List<String> players = new ArrayList<>();
        List<String> trainings = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String player = tenRecruits();
            players.add(player);
            trainings.add(post(player, "/api/staff/training", Map.of("area", "CABIN", "step", "ENTRY", "workers", 2))
                    .getBody().path("requestId").asText());
        }
        clock.advance(Duration.ofMinutes(3));
        Callable<Integer> run = () -> {
            int handled = 0;
            com.airlinemanager.staff.application.port.in.TimeOutTrainingsUseCase.Batch batch;
            do {
                batch = trainingTimeouts.timeOutTrainingBatch(25);
                handled += batch.handled();
            } while (batch.claimed() == 25);
            return handled;
        };
        inParallel(List.of(run, run, run));
        String in = "('" + String.join("','", players) + "')";
        assertThat(count("SELECT count(*) FROM staff.training_request WHERE player_id IN " + in
                + " AND status = 'TIMED_OUT'")).isEqualTo(3);

        String player = players.get(0);
        debited(player, trainings.get(0), 800, "staff.training");
        await("the late debit refunded", () -> count("SELECT count(*) FROM staff.outbox_event WHERE event_type ="
                + " 'wallet.CreditRequested' AND payload->>'reason' = 'staff.refund' AND payload->>'playerId' = '"
                + player + "'") == 1);
        assertThat(get(player, "/api/staff").getBody().path("levels").path("recruits").asInt()).isEqualTo(10);
    }

    // --- round 13 (brief U-e): research perks -----------------------------------------------------------

    static String researched(String player, String researchId, String kind, int value) {
        return envelope("research.ResearchCompleted", player, Instant.now(), """
                {"playerId":"%s","researchId":"%s","completedAt":"%s","effects":[{"kind":"%s","value":%d}]}"""
                .formatted(player, researchId, Instant.now(), kind, value));
    }

    @Test
    void researchPerksLowerTheCostsAndRaiseTheCover() throws InterruptedException {
        String player = tenRecruits();
        String hiringDiscount = researched(player, "GEN-STAFF-1", "HIRING_DISCOUNT_PERCENT", 20);
        send(RESEARCH_EVENTS, player, hiringDiscount);
        send(RESEARCH_EVENTS, player, hiringDiscount); // redelivered
        send(RESEARCH_EVENTS, player, researched(player, "GEN-STAFF-2", "TRAINING_DISCOUNT_PERCENT", 25));
        send(RESEARCH_EVENTS, player, researched(player, "GEN-STAFF-3", "MANAGER_COVER_BONUS", 10));

        JsonNode staff = awaitBody(player, "/api/staff", "the three perks",
                b -> b.path("perks").path("managerCoverBonus").asInt() == 10);
        assertThat(staff.path("perks").path("hiringDiscountPercent").asInt()).isEqualTo(20);
        assertThat(staff.path("perks").path("trainingDiscountPercent").asInt()).isEqualTo(25);
        assertThat(staff.path("wages").path("hiringCost").asLong()).isEqualTo(240);
        assertThat(staff.path("wages").path("trainingCost").path("ENTRY").asLong()).isEqualTo(300);
        assertThat(staff.path("managers").path("coverPerManager").asInt()).isEqualTo(50);
        assertThat(count("SELECT count(*) FROM staff.research_perk WHERE player_id = '" + player + "'")).isEqualTo(1);

        assertThat(post(player, "/api/staff/hiring", Map.of("workers", 5)).getBody().path("cost").asLong())
                .isEqualTo(1_200);
        assertThat(post(player, "/api/staff/training", Map.of("area", "GROUND", "step", "ENTRY", "workers", 10))
                .getBody().path("cost").asLong()).isEqualTo(3_000);
    }

    // --- helpers ---------------------------------------------------------------------------------------

    static String envelope(String type, String aggregateId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Test","aggregateId":"%s",
                 "occurredAt":"%s","producer":"test","payload":%s}"""
                .formatted(UUID.randomUUID(), type, aggregateId, occurredAt, payload);
    }

    static void send(String topic, String key, String value) {
        try {
            producer.send(new ProducerRecord<>(topic, key, value)).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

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

    ResponseEntity<JsonNode> get(String player, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> post(String player, String path, Object body) {
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, auth(player)), JsonNode.class);
    }

    JsonNode awaitBody(String player, String path, String what, Predicate<JsonNode> check) throws InterruptedException {
        JsonNode[] last = new JsonNode[1];
        await(what, () -> {
            ResponseEntity<JsonNode> response = get(player, path);
            last[0] = response.getBody();
            return response.getStatusCode().is2xxSuccessful() && check.test(last[0]);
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

    /** The player's events of one type on a topic, in order, once at least {@code expected} have arrived. */
    static List<JsonNode> events(String topic, String player, String type, int expected) throws InterruptedException {
        List<JsonNode> events = new ArrayList<>();
        await(expected + " " + type + " of " + player, () -> {
            events.clear();
            readTopic(topic, Duration.ofSeconds(2), r -> player.equals(r.key())).stream()
                    .map(r -> json(r.value())).filter(j -> type.equals(j.path("eventType").asText()))
                    .forEach(events::add);
            return events.size() >= expected;
        });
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

    /** Real time plus an offset the tests move. */
    static class OffsetClock extends Clock {
        private volatile Duration offset = Duration.ZERO;

        void advance(Duration by) { offset = offset.plus(by); }
        void reset() { offset = Duration.ZERO; }

        @Override public Instant instant() { return Instant.now().plus(offset); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }
}
