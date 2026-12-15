package com.airlinemanager.network;

import com.airlinemanager.network.adapter.in.scheduling.PaymentTimeoutJob;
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
 * Shared set-up of the Testcontainers tests: real Postgres and Kafka, a fake wallet that answers
 * debit and credit requests on {@code wallet.wallet.events.v1}, and a JDK stub that plays
 * world-service. The payment timeout job is run by hand with a test clock (its schedule is off).
 *
 * <p>The containers and fakes are singletons started once per JVM (not {@code @Container}), so every
 * subclass shares them and the cached Spring context; Ryuk removes the containers at the end.
 */
@Tag("integration")
@Import(NetworkIntegrationTestSupport.TestBeans.class) // a nested @TestConfiguration of a superclass is not detected
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + NetworkIntegrationTestSupport.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.network.scheduling.enabled=false"
})
abstract class NetworkIntegrationTestSupport {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String ROUTE_TOPIC = "network.route.events.v1";
    static final String HUB_TOPIC = "network.hub.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String WALLET_DLT = "wallet.wallet.events.v1.network-service.dlt";
    static final long STARTING_CASH = 5_000_000;

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    static final HttpServer WORLD = startWorld();
    static final FakeWallet WALLET = new FakeWallet();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=network");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("app.network.world-url", () -> "http://localhost:" + WORLD.getAddress().getPort());
    }

    /** Test clock (moved by hand for the timeout) and the wallet's answer topic, which wallet-service owns. */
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
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired PaymentTimeoutJob timeoutJob;
    @Autowired OffsetClock clock;
    static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeEach
    void startFakeWallet() {
        WALLET.startOnce(KAFKA.getBootstrapServers());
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

    ResponseEntity<JsonNode> open(String player, String from, String to) {
        return http.exchange("/api/network/routes", HttpMethod.POST,
                new HttpEntity<>(Map.of("from", from, "to", to), auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> buyHub(String player, String iata) {
        return http.exchange("/api/network/hubs", HttpMethod.POST,
                new HttpEntity<>(Map.of("iata", iata), auth(player)), JsonNode.class);
    }

    /** Buys the player's first hub, which is free and active at once. */
    String freeHub(String player, String iata) {
        ResponseEntity<JsonNode> hub = buyHub(player, iata);
        assertThat(hub.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(hub.getBody().get("status").asText()).isEqualTo("ACTIVE");
        return hub.getBody().get("hubId").asText();
    }

    ResponseEntity<JsonNode> requestAudit(String player, String from, String to) {
        return http.exchange("/api/network/audits", HttpMethod.POST,
                new HttpEntity<>(Map.of("from", from, "to", to), auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> get(String player, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> delete(String player, String routeId) {
        return http.exchange("/api/network/routes/" + routeId, HttpMethod.DELETE, new HttpEntity<>(auth(player)),
                JsonNode.class);
    }

    JsonNode awaitStatus(String player, String routeId, String status) throws InterruptedException {
        return awaitStatusAt(player, "/api/network/routes/" + routeId, status);
    }

    /** Polls a route, hub or audit resource until it has the status. */
    JsonNode awaitStatusAt(String player, String path, String status) throws InterruptedException {
        JsonNode[] last = new JsonNode[1];
        await(path + " to become " + status, () -> {
            last[0] = get(player, path).getBody();
            return status.equals(last[0].get("status").asText());
        });
        return last[0];
    }

    /** Runs the payment timeout job as if {@code later} had passed. */
    void runTimeoutJobAfter(Duration later) {
        clock.advance(later);
        try {
            timeoutJob.run();
        } finally {
            clock.reset();
        }
    }

    long routeRows(String player) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM network.route WHERE player_id = CAST(:id AS uuid)")
                .setParameter("id", player).getSingleResult()).longValue());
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

    /** The player's route events, in order, once at least {@code expected} have arrived. */
    List<JsonNode> routeEvents(String player, int expected) throws InterruptedException {
        return events(ROUTE_TOPIC, player, expected);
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

    /** A world-service AirportResponse with the round 4 market fields. */
    /** An airport as world-service answers since round 7, with {@code marketSize} (ADR 0023). */
    static String airport(String iata, String name, String country, double lat, double lon, int runwayCategory,
                          long passengers, int stars, long tax, int marketSize) {
        String json = airport(iata, name, country, lat, lon, runwayCategory, passengers, stars, tax);
        return json.substring(0, json.length() - 1) + ",\"marketSize\":" + marketSize + "}";
    }

    /** An airport as world-service answered before round 7: no {@code marketSize}. */
    static String airport(String iata, String name, String country, double lat, double lon, int runwayCategory,
                          long passengers, int stars, long tax) {
        return """
                {"iata":"%s","name":"%s","city":"%s","countryCode":"%s","countryName":"Somewhere","continent":"XX",
                 "latitude":%s,"longitude":%s,"runwayMeters":4000,"runwayCategory":%d,"annualPassengers":%d,
                 "trafficStars":%d,"taxPerFlight":%d}""".formatted(iata, name, name, country, lat, lon, runwayCategory,
                passengers, stars, tax);
    }

    /**
     * world-service: seven airports (SHJ is 17 km from DXB; NRT and ICN without a market size, as before
     * round 7); requires a bearer token like the real one.
     */
    static HttpServer startWorld() {
        Map<String, String> airports = Map.of(
                "DXB", airport("DXB", "Dubai", "AE", 25.2528, 55.3644, 10, 87_000_000, 5, 4_850, 10),
                "LHR", airport("LHR", "Heathrow", "GB", 51.47, -0.4543, 10, 80_000_000, 5, 4_500, 10),
                "JFK", airport("JFK", "JFK", "US", 40.6413, -73.7781, 9, 62_000_000, 5, 3_600, 10),
                "CDG", airport("CDG", "Paris", "FR", 49.0097, 2.5479, 10, 67_000_000, 5, 3_850, 10),
                "SHJ", airport("SHJ", "Sharjah", "AE", 25.3286, 55.5172, 8, 15_000_000, 3, 1_250, 6),
                // As an older World answers them: no marketSize (ADR 0023, optional in the ACL).
                "NRT", airport("NRT", "Narita", "JP", 35.772, 140.3929, 10, 33_000_000, 4, 2_150),
                "ICN", airport("ICN", "Incheon", "KR", 37.4602, 126.4407, 10, 56_000_000, 4, 3_300));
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
     * Plays wallet-service: reads {@code wallet.wallet.commands.v1} and answers debits on
     * {@code wallet.wallet.events.v1} (debited or rejected by balance). Silenced players get no answer.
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
            if (!"wallet.DebitRequested".equals(command.get("eventType").asText()) || silent.contains(player)) {
                return; // credits (refunds) are only recorded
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
                    {"playerId":"%s","requestId":"%s","currency":"CASH","amount":%d,"reason":"any",
                     "balances":{"CASH":%d,"CREDITS":100,"PRESTIGE":0,"RESEARCH_POINTS":0}%s}"""
                    .formatted(player, requestId, amount, cash(player),
                            rejectionCode == null ? "" : ",\"rejectionCode\":\"" + rejectionCode + "\"");
            String envelope = """
                    {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Wallet",
                     "aggregateId":"%s","occurredAt":"%s","producer":"wallet-service","payload":%s}"""
                    .formatted(UUID.randomUUID(), type, player, Instant.now(), payload);
            send(WALLET_EVENTS, player, envelope);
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
