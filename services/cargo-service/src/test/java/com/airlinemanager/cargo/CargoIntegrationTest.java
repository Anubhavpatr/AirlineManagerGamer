package com.airlinemanager.cargo;

import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.domain.model.CargoRequestIds;
import com.airlinemanager.cargo.domain.model.PlayerId;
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
 * Round 13 brief, Part 1 (Testcontainers): cargo through Kafka from network, fleet, research and wallet (replicas,
 * unlocks, rates, services, one settled day); concurrent settlement runs settle each player-day once; the V1 schema.
 * Real Postgres and Kafka; the job's schedule is off (the tests run the use case by hand, concurrently). Game time:
 * the world starts once at speed 1 on Monday 2031-01-06; {@link OffsetClock} moves it.
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + CargoIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.cargo.scheduling.enabled=false"
})
class CargoIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String ROUTE_EVENTS = "network.route.events.v1";
    static final String AIRCRAFT_EVENTS = "fleet.aircraft.events.v1";
    static final String WORLD_EVENTS = "world.world.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String RESEARCH_EVENTS = "research.research.events.v1";
    static final String SERVICES_EVENTS = "cargo.services.events.v1";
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
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=cargo");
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

        @Bean NewTopic routeEvents() { return topic(ROUTE_EVENTS, 3); }
        @Bean NewTopic aircraftEvents() { return topic(AIRCRAFT_EVENTS, 3); }
        @Bean NewTopic researchEvents() { return topic(RESEARCH_EVENTS, 3); }
        @Bean NewTopic worldEvents() { return topic(WORLD_EVENTS, 1); }
        @Bean NewTopic walletEvents() { return topic(WALLET_EVENTS, 3); }
        @Bean NewTopic walletCommands() { return topic(WALLET_COMMANDS, 3); }

        static NewTopic topic(String name, int partitions) {
            return TopicBuilder.name(name).partitions(partitions).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OffsetClock clock;
    @Autowired SettleCargoDaysUseCase settlement;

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
        await("the game clock to be cached", () -> count("SELECT count(*) FROM cargo.game_clock") == 1);
        worldStarted = true;
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void cargoThroughKafkaFromNetworkFleetResearchAndWallet() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        openRoute(player, route);
        assignFreighter(player, route, UUID.randomUUID().toString());
        JsonNode cargo = awaitBody(player, "/api/cargo", "the route with its freighter",
                b -> b.path("routes").path(0).path("freighters").asInt() == 1);
        assertThat(cargo.path("unlocked").asBoolean()).isFalse();
        assertThat(cargo.path("gameDay").asText()).isEqualTo("2031-01-06");
        assertThat(cargo.path("routes").get(0).path("demandPerDay").asLong()).isEqualTo(140);
        assertThat(cargo.path("routes").get(0).path("referenceRate").asLong()).isEqualTo(609);
        assertThat(cargo.path("routes").get(0).path("capacityPerDay").asLong()).isEqualTo(60);
        assertThat(put(player, "/api/cargo/services/BONDED_WAREHOUSE", Map.of("setting", 1)).getBody().path("code")
                .asText()).isEqualTo("cargo.not_unlocked");

        unlockCargo(player);
        send(RESEARCH_EVENTS, player, research(player, "CRG-SVC-PRIORITY_RAMP", """
                {"kind":"CARGO_SERVICE_UNLOCK","ref":"PRIORITY_RAMP:BUDGET","value":null},
                {"kind":"CARGO_SERVICE_UNLOCK","ref":"PRIORITY_RAMP:PREMIUM","value":null}"""));
        awaitBody(player, "/api/cargo", "the cargo unlock", b -> b.path("unlocked").asBoolean());
        awaitBody(player, "/api/cargo/services", "the service unlock",
                b -> b.path("services").path(0).path("premiumUnlocked").asBoolean());

        ResponseEntity<JsonNode> rate = put(player, "/api/cargo/routes/" + route + "/rate", Map.of("rate", 700));
        assertThat(rate.getStatusCode().value()).isEqualTo(200);
        assertThat(rate.getBody().path("nextRate").asLong()).isEqualTo(700);
        assertThat(put(player, "/api/cargo/routes/" + route + "/rate", Map.of("rate", 650)).getBody().path("code")
                .asText()).isEqualTo("cargo.rate_change_cooldown");
        assertThat(put(player, "/api/cargo/services/PRIORITY_RAMP", Map.of("setting", 2)).getStatusCode().value())
                .isEqualTo(200);
        JsonNode services = put(player, "/api/cargo/services/BONDED_WAREHOUSE", Map.of("setting", 1)).getBody();
        assertThat(services.path("services").get(0).path("nextSetting").asInt()).isEqualTo(2);
        assertThat(services.path("services").get(2).path("effectiveFrom").asText()).isEqualTo("2031-01-07");
        List<JsonNode> changed = events(SERVICES_EVENTS, player, "cargo.CargoServicesChanged", 1);
        assertThat(changed).hasSize(1); // PRIORITY_RAMP does not touch the penalty
        assertThat(changed.get(0).path("eventVersion").asInt()).isEqualTo(1);
        assertThat(changed.get(0).path("payload").path("passengerDemandPenaltyBp").asInt()).isEqualTo(100);

        clock.advance(Duration.ofDays(1)); // Monday has ended; it ran on the old rate and settings
        assertThat(settlement.settleNext(PlayerId.of(player), MONDAY).net()).isEqualTo(56_304);
        JsonNode credit = events(WALLET_COMMANDS, player, "wallet.CreditRequested", 1).get(0).path("payload");
        String request = CargoRequestIds.day(PlayerId.of(player), MONDAY).toString();
        assertThat(credit.path("requestId").asText()).isEqualTo(request);
        assertThat(credit.path("reason").asText()).isEqualTo("cargo.revenue");
        assertThat(credit.path("currency").asText()).isEqualTo("CASH");
        assertThat(credit.path("amount").asLong()).isEqualTo(56_304);
        JsonNode day = get(player, "/api/cargo/results").getBody().get(0);
        assertThat(day.path("status").asText()).isEqualTo("PENDING");
        assertThat(day.path("tonnes").asLong()).isEqualTo(120);
        assertThat(get(player, "/api/cargo").getBody().path("passengerDemandPenaltyBp").asInt()).isEqualTo(100);
        send(WALLET_EVENTS, player, envelope("wallet.WalletCredited", player, Instant.now(), """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":56304,"reason":"cargo.revenue",
                 "balances":{"CASH":1}}""".formatted(player, request)));
        awaitBody(player, "/api/cargo/results", "the settled day",
                b -> "SETTLED".equals(b.path(0).path("status").asText()));
    }

    @Test
    void twoSettlementRunsSettleEachPlayerDayOnce() throws Exception {
        List<String> players = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            String player = UUID.randomUUID().toString();
            String route = UUID.randomUUID().toString();
            players.add(player);
            openRoute(player, route);
            assignFreighter(player, route, UUID.randomUUID().toString());
            unlockCargo(player);
        }
        String in = "('" + String.join("','", players) + "')";
        for (String table : List.of("cargo_route", "freighter_segment", "cargo_cursor")) {
            await("30 rows in " + table, () -> count("SELECT count(*) FROM cargo." + table + " WHERE player_id IN "
                    + in) == 30);
        }
        clock.advance(Duration.ofDays(1)); // Monday has ended
        LocalDate last = settlement.lastCompleteGameDay().orElseThrow();
        assertThat(last).isEqualTo(MONDAY);

        Callable<Object> run = () -> {
            PlayerId after = null;
            List<PlayerId> claimed;
            do {
                claimed = settlement.claimDue(after, last, SettleCargoDaysUseCase.MAX_BATCH);
                for (PlayerId p : claimed) {
                    settlement.settleNext(p, last);
                    after = p;
                }
            } while (claimed.size() == SettleCargoDaysUseCase.MAX_BATCH);
            return null;
        };
        inParallel(List.of(run, run, run, run));
        inParallel(List.of(run, run)); // a second pass picks up players skipped while locked elsewhere

        assertThat(count("SELECT count(*) FROM cargo.cargo_day WHERE player_id IN " + in)).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM cargo.cargo_day WHERE player_id IN " + in
                + " AND game_day = '2031-01-06' AND net = 56304 AND status = 'PENDING'")).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM cargo.outbox_event WHERE event_type = 'wallet.CreditRequested'"
                + " AND payload->>'reason' = 'cargo.revenue' AND payload->>'playerId' IN " + in)).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM cargo.cargo_cursor WHERE player_id IN " + in
                + " AND next_game_day = '2031-01-07'")).isEqualTo(30);
    }

    @Test
    void aRouteClosedBeforeItWasSeenOpenedStaysClosed() throws InterruptedException {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        send(ROUTE_EVENTS, player, envelope("network.RouteClosed", player, Instant.now(),
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(route, player)));
        openRoute(player, route);
        String other = UUID.randomUUID().toString();
        openRoute(player, other); // same key, so handled last
        JsonNode cargo = awaitBody(player, "/api/cargo", "the open route", b -> !b.path("routes").isEmpty());
        assertThat(cargo.path("routes")).hasSize(1);
        assertThat(cargo.path("routes").get(0).path("routeId").asText()).isEqualTo(other);
        assertThat(count("SELECT count(*) FROM cargo.cargo_route WHERE route_id = '" + route
                + "' AND status = 'CLOSED' AND from_iata IS NULL")).isEqualTo(1);
    }

    @Test
    void theMigrationIsTheOnlyOne() {
        Flyway flyway = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()).schemas("cargo").load();
        // The row "<< Flyway Schema Creation >>" is listed too and has no version.
        assertThat(flyway.info().applied()).filteredOn(m -> m.getVersion() != null)
                .extracting(m -> m.getVersion().getVersion()).containsExactly("1");
        for (String table : List.of("cargo_route", "cargo_rate_history", "freighter_segment", "cargo_unlock",
                "cargo_services", "cargo_service_setting", "cargo_cursor", "cargo_day", "game_clock", "outbox_event",
                "processed_event", "job_lease")) {
            assertThat(count("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'cargo'"
                    + " AND table_name = '" + table + "'")).as(table).isEqualTo(1);
        }
    }

    // --- helpers ---------------------------------------------------------------------------------------

    static void openRoute(String player, String route) {
        send(ROUTE_EVENTS, player, envelope("network.RouteOpened", player, Instant.now(), """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","distanceKm":5492,"hubId":"h",
                 "fromMarketSize":10,"toMarketSize":10}""".formatted(route, player)));
    }

    /** A 60 t freighter that leaves every Monday at 23:00 (game time starts on Monday at 00:01). */
    static void assignFreighter(String player, String route, String aircraft) {
        send(AIRCRAFT_EVENTS, player, envelope("fleet.AircraftAssigned", player, Instant.now(), """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","cargoTonnes":60,"departures":[1380],
                 "roundTripMinutes":1020}""".formatted(aircraft, player, route)));
    }

    static void unlockCargo(String player) {
        send(RESEARCH_EVENTS, player, research(player, "GEN-CARGO-1", "{\"kind\":\"CARGO_UNLOCKED\"}"));
    }

    static String research(String player, String researchId, String effects) {
        return envelope("research.ResearchCompleted", player, Instant.now(), """
                {"playerId":"%s","researchId":"%s","track":"CARGO","completedAt":"%s","effects":[%s]}"""
                .formatted(player, researchId, Instant.now(), effects));
    }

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

    ResponseEntity<JsonNode> put(String player, String path, Object body) {
        return http.exchange(path, HttpMethod.PUT, new HttpEntity<>(body, auth(player)), JsonNode.class);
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
