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
 * The whole saga against real Postgres and Kafka: a fake wallet answers debit and credit requests
 * on {@code wallet.wallet.events.v1}, a JDK stub plays world-service. The payment timeout job is
 * run by hand with a test clock (its schedule is switched off).
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + NetworkServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.network.scheduling.enabled=false"
})
class NetworkServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String ROUTE_TOPIC = "network.route.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String WALLET_DLT = "wallet.wallet.events.v1.network-service.dlt";
    static final long STARTING_CASH = 5_000_000;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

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

    @AfterAll
    static void stop() {
        WALLET.stop();
        WORLD.stop(0);
    }

    // --- tests ---------------------------------------------------------------------------------

    @Test
    void paidRouteBecomesActiveAndCanBeClosed() throws Exception {
        String player = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> opened = open(player, "dxb", "LHR");

        assertThat(opened.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String routeId = opened.getBody().get("routeId").asText();
        long cost = opened.getBody().get("cost").asLong();
        assertThat(opened.getBody().get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(cost).isBetween(50_000 + 100 * 5_460L, 50_000 + 100 * 5_500L);

        JsonNode route = awaitStatus(player, routeId, "ACTIVE");
        assertThat(route.get("from").asText()).isEqualTo("DXB");
        assertThat(route.get("to").asText()).isEqualTo("LHR");
        assertThat(route.get("cost").asLong()).isEqualTo(cost);
        assertThat(route.get("openedAt").isNull()).isFalse();
        assertThat(route.get("cancelReason").isNull()).isTrue();
        assertThat(WALLET.cash(player)).isEqualTo(STARTING_CASH - cost);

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
        assertThat(requested.get("requestId").asText()).isEqualTo(debit.at("/payload/requestId").asText());
        JsonNode open = events.get(1).get("payload");
        assertThat(open.get("fromLat").asDouble()).isEqualTo(25.2528);
        assertThat(open.get("fromLon").asDouble()).isEqualTo(55.3644);
        assertThat(open.get("toLat").asDouble()).isEqualTo(51.47);
        assertThat(open.get("toLon").asDouble()).isEqualTo(-0.4543);
        assertThat(open.get("distanceKm").asLong()).isEqualTo(route.get("distanceKm").asLong());
    }

    @Test
    void routeWithoutEnoughCashIsCancelledAndCostsNothing() throws Exception {
        String player = UUID.randomUUID().toString();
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

        // The pair is free again: with enough cash the next attempt opens.
        WALLET.setCash(player, STARTING_CASH);
        String second = open(player, "JFK", "LHR").getBody().get("routeId").asText();
        awaitStatus(player, second, "ACTIVE");
    }

    @Test
    void unansweredPaymentTimesOutAndALatePaymentIsRefundedOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        WALLET.silence(player); // e.g. the debit request was dead-lettered by the wallet
        String routeId = open(player, "DXB", "JFK").getBody().get("routeId").asText();
        JsonNode debit = WALLET.awaitCommands(player, 1).get(0);
        String requestId = debit.at("/payload/requestId").asText();
        long cost = debit.at("/payload/amount").asLong();

        timeoutJob.run();
        assertThat(get(player, "/api/network/routes/" + routeId).getBody().get("status").asText())
                .isEqualTo("PENDING_PAYMENT"); // not overdue yet

        clock.advance(Duration.ofMinutes(11));
        try {
            timeoutJob.run();
        } finally {
            clock.reset();
        }
        JsonNode cancelled = get(player, "/api/network/routes/" + routeId).getBody();
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asText()).isEqualTo("network.payment_timeout");

        // The debit is applied after all (e.g. replayed from the DLT), twice.
        WALLET.answer(player, "wallet.WalletDebited", requestId, cost, null);
        WALLET.answer(player, "wallet.WalletDebited", requestId, cost, null);

        List<JsonNode> commands = WALLET.awaitCommands(player, 2);
        Thread.sleep(2_000); // give a wrong second refund time to show up
        commands = WALLET.commands(player);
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
            WALLET.silence(player); // keep the route pending: it must still block the pair
            List<Callable<HttpStatus>> requests = List.of(
                    () -> HttpStatus.valueOf(open(player, "DXB", "LHR").getStatusCode().value()),
                    () -> HttpStatus.valueOf(open(player, "LHR", "DXB").getStatusCode().value()),
                    () -> HttpStatus.valueOf(open(player, "dxb", "lhr").getStatusCode().value()),
                    () -> HttpStatus.valueOf(open(player, "LHR", "DXB").getStatusCode().value()));

            List<HttpStatus> statuses = inParallel(requests);

            assertThat(statuses).filteredOn(s -> s == HttpStatus.ACCEPTED).hasSize(1);
            assertThat(statuses).filteredOn(s -> s == HttpStatus.CONFLICT).hasSize(3);
            assertThat(routeRows(player)).isEqualTo(1);
        }
    }

    @Test
    void requestErrorsAndOwnership() {
        String player = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> unknown = open(player, "DXB", "XXX");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknown.getBody().get("code").asText()).isEqualTo("network.airport_not_found");
        ResponseEntity<JsonNode> same = open(player, "DXB", "dxb");
        assertThat(same.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(same.getBody().get("code").asText()).isEqualTo("network.same_airport");

        String routeId = open(player, "LHR", "DXB").getBody().get("routeId").asText();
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
        String routeId = open(player, "DXB", "LHR").getBody().get("routeId").asText();
        awaitStatus(player, routeId, "ACTIVE");
    }

    @Test
    void everythingLivesInTheNetworkSchema() {
        Object publicInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('public.processed_event') AS text)").getSingleResult());
        Object networkRoute = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('network.route') AS text)").getSingleResult());
        assertThat(publicInbox).isNull();
        assertThat(networkRoute).isNotNull();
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

    ResponseEntity<JsonNode> get(String player, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(auth(player)), JsonNode.class);
    }

    ResponseEntity<JsonNode> delete(String player, String routeId) {
        return http.exchange("/api/network/routes/" + routeId, HttpMethod.DELETE, new HttpEntity<>(auth(player)),
                JsonNode.class);
    }

    JsonNode awaitStatus(String player, String routeId, String status) throws InterruptedException {
        JsonNode[] last = new JsonNode[1];
        await("route " + routeId + " to become " + status, () -> {
            last[0] = get(player, "/api/network/routes/" + routeId).getBody();
            return status.equals(last[0].get("status").asText());
        });
        return last[0];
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
        List<JsonNode> events = new ArrayList<>();
        await(expected + " route events of " + player, () -> {
            events.clear();
            readTopic(ROUTE_TOPIC, Duration.ofSeconds(2), r -> player.equals(r.key()))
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

    /** world-service: three airports; requires a bearer token like the real one. */
    static HttpServer startWorld() {
        Map<String, String> airports = Map.of(
                "DXB", "{\"iata\":\"DXB\",\"name\":\"Dubai\",\"latitude\":25.2528,\"longitude\":55.3644}",
                "LHR", "{\"iata\":\"LHR\",\"name\":\"Heathrow\",\"latitude\":51.47,\"longitude\":-0.4543}",
                "JFK", "{\"iata\":\"JFK\",\"name\":\"JFK\",\"latitude\":40.6413,\"longitude\":-73.7781}");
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
                    {"playerId":"%s","requestId":"%s","currency":"CASH","amount":%d,"reason":"route.open",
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
