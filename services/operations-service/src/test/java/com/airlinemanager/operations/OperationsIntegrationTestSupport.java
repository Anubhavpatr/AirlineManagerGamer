package com.airlinemanager.operations;

import com.airlinemanager.operations.adapter.in.scheduling.StudyTimeoutJob;
import com.airlinemanager.operations.application.port.in.DayOutcome;
import com.airlinemanager.operations.application.port.in.SettleGameDaysUseCase;
import com.airlinemanager.operations.domain.model.PlayerId;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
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
import java.net.InetSocketAddress;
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
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared set-up of the Testcontainers tests: real Postgres and Kafka, a fake wallet that answers
 * debits by balance and every credit on {@code wallet.wallet.events.v1}, a JDK stub that plays
 * world-service, and helpers that publish the upstream events in the producers' payload shapes.
 *
 * <p>The game world starts once per JVM at speed 1 with the game at Monday 2026-12-14 10:00 (real
 * time minus 10 h maps to game midnight). Tests move time with {@link OffsetClock}, reset after each
 * test; every test uses fresh player ids. The jobs' schedules are off: tests run them by hand.
 */
@Tag("integration")
@Import(OperationsIntegrationTestSupport.TestBeans.class) // a nested @TestConfiguration of a superclass is not detected
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + OperationsIntegrationTestSupport.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.operations.scheduling.enabled=false"
})
abstract class OperationsIntegrationTestSupport {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String ROUTE_EVENTS = "network.route.events.v1";
    static final String AIRCRAFT_EVENTS = "fleet.aircraft.events.v1";
    static final String WORLD_EVENTS = "world.world.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String RESULT_EVENTS = "operations.result.events.v1";
    static final String MARKET_EVENTS = "operations.market.events.v1";
    static final String RESEARCH_EVENTS = "research.research.events.v1";
    static final long STARTING_CASH = 5_000_000;
    static final Instant GAME_EPOCH = Instant.parse("2026-12-14T00:00:00Z");
    /** Every day at 23:59: a route opened any time of a day flies that day. */
    static final List<Integer> DAILY_AT_2359 = IntStream.range(0, 7).mapToObj(d -> d * 1440 + 1439).toList();

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    static final HttpServer WORLD = startWorld();
    static final FakeWallet WALLET = new FakeWallet();
    static volatile boolean worldStarted;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=operations");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("app.operations.world-url", () -> "http://localhost:" + WORLD.getAddress().getPort());
    }

    /** Test clock and the topics other services own, so the listeners have them from the start. */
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
            return TopicBuilder.name(ROUTE_EVENTS).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic aircraftEventsTopic() {
            return TopicBuilder.name(AIRCRAFT_EVENTS).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic worldEventsTopic() {
            return TopicBuilder.name(WORLD_EVENTS).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic researchEventsTopic() {
            return TopicBuilder.name(RESEARCH_EVENTS).partitions(3).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OffsetClock clock;
    @Autowired SettleGameDaysUseCase settlement;
    @Autowired StudyTimeoutJob studyTimeoutJob;
    static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeEach
    void startFakesAndTheWorld() throws InterruptedException {
        WALLET.startOnce(KAFKA.getBootstrapServers());
        startWorldOnce();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private synchronized void startWorldOnce() throws InterruptedException {
        if (worldStarted) {
            return;
        }
        Instant now = Instant.now();
        Instant startedAt = now.minus(Duration.ofHours(10));
        send(WORLD_EVENTS, "world-1", envelope("world.GameWorldStarted", "GameWorld", "world-1", now, """
                {"worldId":"world-1","gameEpoch":"%s","startedAt":"%s","speed":1}""".formatted(GAME_EPOCH, startedAt)));
        await("the game clock to be cached", () -> count("SELECT count(*) FROM operations.game_clock") == 1);
        worldStarted = true;
    }

    // --- upstream events, in the producers' payload shapes ---------------------------------------

    /** network.RouteOpened v1 as network-service publishes it; sizes only if given (round 7). */
    void routeOpened(String player, String route, long distanceKm, Integer fromSize, Integer toSize) {
        String sizes = fromSize == null ? "" : ",\"fromMarketSize\":%d,\"toMarketSize\":%d".formatted(fromSize, toSize);
        send(ROUTE_EVENTS, player, envelope("network.RouteOpened", "Route", route, clock.instant(), """
                {"routeId":"%s","playerId":"%s","from":"DXB","to":"LHR","fromLat":25.2528,"fromLon":55.3644,
                 "toLat":51.47,"toLon":-0.4543,"distanceKm":%d,"hubId":"%s"%s}"""
                .formatted(route, player, distanceKm, UUID.randomUUID(), sizes)));
    }

    void routeClosed(String player, String route) {
        send(ROUTE_EVENTS, player, envelope("network.RouteClosed", "Route", route, clock.instant(),
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(route, player)));
    }

    /** fleet.AircraftAssigned v1 with the round 7 supply fields. */
    void aircraftAssigned(String player, String aircraft, String route, int economy, int business, int first,
                          long distanceKm, List<Integer> departures) {
        send(AIRCRAFT_EVENTS, player, envelope("fleet.AircraftAssigned", "Aircraft", aircraft, clock.instant(), """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":%d,"departures":%s,
                 "economy":%d,"business":%d,"first":%d,"cruiseKmh":800,"roundTripMinutes":600,"distanceKm":%d}"""
                .formatted(aircraft, player, route, departures.size(), departures, economy, business, first,
                        distanceKm)));
    }

    /** fleet.AircraftAssigned v1 as fleet-service published it in round 6: no supply fields. */
    void aircraftAssignedRound6(String player, String aircraft, String route, List<Integer> departures) {
        send(AIRCRAFT_EVENTS, player, envelope("fleet.AircraftAssigned", "Aircraft", aircraft, clock.instant(), """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":%d,"departures":%s}"""
                .formatted(aircraft, player, route, departures.size(), departures)));
    }

    void aircraftUnassigned(String player, String aircraft, String route) {
        send(AIRCRAFT_EVENTS, player, envelope("fleet.AircraftUnassigned", "Aircraft", aircraft, clock.instant(), """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","reason":"PLAYER"}""".formatted(aircraft, player, route)));
    }

    static String envelope(String type, String aggregateType, String aggregateId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"%s","aggregateId":"%s",
                 "occurredAt":"%s","producer":"test","payload":%s}"""
                .formatted(UUID.randomUUID(), type, aggregateType, aggregateId, occurredAt, payload);
    }

    static void send(String topic, String key, String value) {
        WALLET.send(topic, key, value);
    }

    // --- settlement --------------------------------------------------------------------------------

    /** The settlement job's work without its lease: claims due players and settles them, oldest day first. */
    int settleEverything() {
        LocalDate lastComplete = settlement.lastCompleteGameDay().orElseThrow();
        int settled = 0;
        PlayerId after = null;
        while (true) {
            List<PlayerId> claimed = settlement.claimDue(after, lastComplete, SettleGameDaysUseCase.MAX_BATCH);
            for (PlayerId player : claimed) {
                for (int step = 0; step < 10; step++) {
                    DayOutcome outcome = settlement.settleNext(player, lastComplete);
                    if (outcome.kind() == DayOutcome.Kind.SETTLED) {
                        settled++;
                    }
                    if (!outcome.progressed()) {
                        break;
                    }
                }
                after = player;
            }
            if (claimed.size() < SettleGameDaysUseCase.MAX_BATCH) {
                return settled;
            }
        }
    }

    // --- HTTP and database helpers -------------------------------------------------------------------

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

    ResponseEntity<JsonNode> put(String player, String path, Object body) {
        return http.exchange(path, HttpMethod.PUT, new HttpEntity<>(body, auth(player)), JsonNode.class);
    }

    /** Polls {@code path} until {@code check} holds; returns the last body. */
    JsonNode awaitBody(String player, String path, String what, Predicate<JsonNode> check) throws InterruptedException {
        JsonNode[] last = new JsonNode[1];
        await(what, () -> {
            ResponseEntity<JsonNode> response = get(player, path);
            last[0] = response.getBody();
            return response.getStatusCode().is2xxSuccessful() && check.test(last[0]);
        });
        return last[0];
    }

    long count(String sql, Object... params) {
        return tx.execute(s -> {
            var query = entityManager.createNativeQuery(sql);
            for (int i = 0; i < params.length; i++) {
                query.setParameter(i + 1, params[i]);
            }
            return ((Number) query.getSingleResult()).longValue();
        });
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

    /** The player's events on a topic, in order, once at least {@code expected} have arrived. */
    List<JsonNode> events(String topic, String player, int expected) throws InterruptedException {
        List<JsonNode> events = new ArrayList<>();
        await(expected + " events of " + player + " on " + topic, () -> {
            events.clear();
            readTopic(topic, Duration.ofSeconds(2), r -> player.equals(r.key()))
                    .forEach(r -> events.add(json(r.value())));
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

    static Set<String> requestIds(List<JsonNode> commands) {
        return commands.stream().map(c -> c.get("payload").get("requestId").asText()).collect(Collectors.toSet());
    }

    // --- fakes -------------------------------------------------------------------------------------

    /** world-service: DXB (5 stars, size 10), LHR (5 stars, no marketSize: a World before round 7). */
    static HttpServer startWorld() {
        Map<String, String> airports = Map.of(
                "DXB", """
                        {"iata":"DXB","name":"Dubai","latitude":25.2528,"longitude":55.3644,"trafficStars":5,"marketSize":10}""",
                "LHR", """
                        {"iata":"LHR","name":"Heathrow","latitude":51.47,"longitude":-0.4543,"trafficStars":5}""");
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/world/airports/", exchange -> {
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                String iata = exchange.getRequestURI().getPath().replaceAll(".*/", "");
                String body = airports.get(iata);
                int status = auth == null || !auth.startsWith("Bearer ") ? 401 : body == null ? 404 : 200;
                byte[] bytes = (status == 200 ? body : "{}").getBytes(StandardCharsets.UTF_8);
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
     * Plays wallet-service: reads {@code wallet.wallet.commands.v1}, answers debits (debited or rejected
     * by balance) and credits (always credited). Silenced players get no answer.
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
            if (silent.contains(player)) {
                return;
            }
            long amount = p.get("amount").asLong();
            String requestId = p.get("requestId").asText();
            if ("wallet.CreditRequested".equals(command.get("eventType").asText())) {
                cash.put(player, cash(player) + amount);
                answer(player, "wallet.WalletCredited", requestId, amount, null);
            } else if (cash(player) >= amount) {
                cash.put(player, cash(player) - amount);
                answer(player, "wallet.WalletDebited", requestId, amount, null);
            } else {
                answer(player, "wallet.WalletDebitRejected", requestId, amount, "wallet.insufficient_funds");
            }
        }

        /** An answer in wallet-service's published language (ADR 0006). */
        void answer(String player, String type, String requestId, long amount, String rejectionCode) {
            String payload = """
                    {"playerId":"%s","requestId":"%s","currency":"CASH","amount":%d,"reason":"any",
                     "balances":{"CASH":%d,"CREDITS":100,"PRESTIGE":0,"RESEARCH_POINTS":0}%s}"""
                    .formatted(player, requestId, amount, cash(player),
                            rejectionCode == null ? "" : ",\"rejectionCode\":\"" + rejectionCode + "\"");
            send(WALLET_EVENTS, player, envelope(type, "Wallet", player, Instant.now(), payload));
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
