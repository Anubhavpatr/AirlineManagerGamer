package com.airlinemanager.research;

import com.airlinemanager.research.application.port.in.BudgetOutcome;
import com.airlinemanager.research.application.port.in.CancelOverduePaymentsUseCase;
import com.airlinemanager.research.application.port.in.CompleteResearchUseCase;
import com.airlinemanager.research.application.port.in.CreditDailyBudgetsUseCase;
import com.airlinemanager.research.application.port.in.JobRowOutcome;
import com.airlinemanager.research.domain.model.PlayerId;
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
 * research-service against real Postgres and Kafka (brief "Tests CI must run"): the purchase saga with a fake
 * wallet (paid, rejected, late debit refunded), two completion / budget workers never acting twice on one
 * row, and the Lab saga. Jobs are off; tests run their use cases by hand. Every test uses a fresh player.
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + ResearchIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.research.scheduling.enabled=false"
})
class ResearchIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String PLAYER_EVENTS = "player.player.events.v1";
    static final String WORLD_EVENTS = "world.world.events.v1";
    static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";
    static final String RESEARCH_EVENTS = "research.research.events.v1";

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    static final FakeWallet WALLET = new FakeWallet();
    static final ObjectMapper MAPPER = new ObjectMapper();
    static volatile boolean worldStarted;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=research");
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

        @Bean
        NewTopic walletEventsTopic() {
            return TopicBuilder.name(WALLET_EVENTS).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic playerEventsTopic() {
            return TopicBuilder.name(PLAYER_EVENTS).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic worldEventsTopic() {
            return TopicBuilder.name(WORLD_EVENTS).partitions(1).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OffsetClock clock;
    @Autowired CompleteResearchUseCase completion;
    @Autowired CreditDailyBudgetsUseCase budgets;
    @Autowired CancelOverduePaymentsUseCase timeouts;

    final String player = UUID.randomUUID().toString();

    @BeforeEach
    void startFakesAndTheWorld() throws InterruptedException {
        WALLET.startOnce(KAFKA.getBootstrapServers());
        startWorldOnce();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // --- tests -----------------------------------------------------------------------------------------

    @Test
    void aPaidResearchRunsAndCompletesExactlyOnceUnderTwoWorkers() throws Exception {
        ResponseEntity<JsonNode> started = post(player, "/api/research/GEN-LAB-1/start", null);
        assertThat(started.getStatusCode().value()).isEqualTo(202);
        assertThat(started.getBody().get("status").asText()).isEqualTo("PAYMENT_PENDING");

        awaitBody(player, "/api/research/GEN-LAB-1", "the research to run",
                b -> "IN_PROGRESS".equals(b.get("status").asText()));
        JsonNode debit = WALLET.awaitCommands(player, 1).get(0).get("payload");
        assertThat(debit.get("currency").asText()).isEqualTo("RESEARCH_POINTS");
        assertThat(debit.get("amount").asLong()).isEqualTo(500_000);
        assertThat(debit.get("reason").asText()).isEqualTo("research.purchase");

        clock.advance(Duration.ofMinutes(6));
        PlayerId id = PlayerId.of(player);
        List<JobRowOutcome> outcomes = inParallel(List.of(() -> completion.completeNext(id),
                () -> completion.completeNext(id)));
        assertThat(outcomes).containsOnlyOnce(JobRowOutcome.APPLIED);

        JsonNode overview = awaitBody(player, "/api/research", "lab level 1", b -> b.get("labLevel").asInt() == 1);
        assertThat(overview.get("active").isNull()).isTrue();
        assertThat(overview.get("dailyBudget").asLong()).isEqualTo(300_000);

        List<JsonNode> completed = events(RESEARCH_EVENTS, player, "research.ResearchCompleted", 1);
        assertThat(completed).hasSize(1);
        JsonNode payload = completed.get(0).get("payload");
        assertThat(payload.get("researchId").asText()).isEqualTo("GEN-LAB-1");
        assertThat(payload.get("track").asText()).isEqualTo("GENERAL");
        assertThat(payload.get("level").asInt()).isEqualTo(1);
        assertThat(payload.get("effects").get(0).get("kind").asText()).isEqualTo("LAB_LEVEL");
        assertThat(payload.get("effects").get(0).get("value").asLong()).isEqualTo(1);
        assertThat(events(RESEARCH_EVENTS, player, "research.ResearchStarted", 1)).hasSize(1);
    }

    @Test
    void aRejectedDebitReturnsTheResearchToAvailableAndASecondAttemptUsesANewRequest() throws Exception {
        WALLET.setBalance(player, "RESEARCH_POINTS", 100);
        post(player, "/api/research/GEN-TEAM-1/start", null);
        awaitBody(player, "/api/research/GEN-TEAM-1", "the research to be available again",
                b -> "AVAILABLE".equals(b.get("status").asText()) && WALLET.commands(player).size() == 1);

        WALLET.setBalance(player, "RESEARCH_POINTS", 10_000_000);
        post(player, "/api/research/GEN-TEAM-1/start", null);
        awaitBody(player, "/api/research/GEN-TEAM-1", "the research to run",
                b -> "IN_PROGRESS".equals(b.get("status").asText()));
        List<JsonNode> commands = WALLET.commands(player);
        assertThat(commands).hasSize(2);
        assertThat(commands.get(0).get("payload").get("requestId").asText())
                .isNotEqualTo(commands.get(1).get("payload").get("requestId").asText());
    }

    @Test
    void aSecondResearchWhileOneIsActiveIsBusy() throws Exception {
        WALLET.silence(player);
        post(player, "/api/research/GEN-LAB-1/start", null);
        ResponseEntity<JsonNode> busy = post(player, "/api/research/GEN-TEAM-1/start", null);
        assertThat(busy.getStatusCode().value()).isEqualTo(409);
        assertThat(busy.getBody().get("code").asText()).isEqualTo("research.busy");
        ResponseEntity<JsonNode> locked = post(player, "/api/research/GEN-LAB-2/start", null);
        assertThat(locked.getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void aLateDebitAfterThePaymentTimeoutIsRefunded() throws Exception {
        WALLET.silence(player);
        post(player, "/api/research/GEN-OFFICE-1/start", null);
        JsonNode debit = WALLET.awaitCommands(player, 1).get(0).get("payload");

        clock.advance(Duration.ofMinutes(3));
        assertThat(timeouts.cancelOverdueResearch(PlayerId.of(player))).isEqualTo(JobRowOutcome.APPLIED);
        awaitBody(player, "/api/research/GEN-OFFICE-1", "the research to be available again",
                b -> "AVAILABLE".equals(b.get("status").asText()));

        WALLET.answer(player, "wallet.WalletDebited", debit.get("requestId").asText(), "RESEARCH_POINTS",
                debit.get("amount").asLong(), null);
        JsonNode refund = WALLET.awaitCommands(player, 2).get(1);
        assertThat(refund.get("eventType").asText()).isEqualTo("wallet.CreditRequested");
        assertThat(refund.get("payload").get("reason").asText()).isEqualTo("research.refund");
        assertThat(refund.get("payload").get("amount").asLong()).isEqualTo(300_000);
    }

    @Test
    void twoBudgetWorkersCreditAGameDayOnce() throws Exception {
        send(PLAYER_EVENTS, player, envelope("player.PlayerCreated", "Player", player, Instant.now(), """
                {"playerId":"%s","displayName":"Ada","avatarUrl":null,"rank":0}""".formatted(player)));
        await("the research cursor", () -> count("SELECT count(*) FROM research.research_cursor WHERE player_id = ?1",
                UUID.fromString(player)) == 1);
        LocalDate today = budgets.currentGameDay().orElseThrow();
        PlayerId id = PlayerId.of(player);
        List<BudgetOutcome> outcomes = inParallel(List.of(() -> budgets.creditNext(id, today),
                () -> budgets.creditNext(id, today)));
        assertThat(outcomes).filteredOn(o -> o.kind() == BudgetOutcome.Kind.CREDITED).hasSize(1);
        assertThat(budgets.creditNext(id, today).kind()).isEqualTo(BudgetOutcome.Kind.NOTHING_DUE);

        List<JsonNode> credits = WALLET.awaitCommands(player, 1);
        Thread.sleep(1000);
        assertThat(WALLET.commands(player)).hasSize(1);
        JsonNode credit = credits.get(0).get("payload");
        assertThat(credit.get("currency").asText()).isEqualTo("RESEARCH_POINTS");
        assertThat(credit.get("amount").asLong()).isEqualTo(200_000);
        assertThat(credit.get("reason").asText()).isEqualTo("research.budget");
    }

    @Test
    void theLabDebitsResearchPointsThenCreditsCash() throws Exception {
        JsonNode lab = get(player, "/api/research/lab").getBody();
        long rate = lab.get("ratePerMille").asLong();
        assertThat(rate).isBetween(500L, 1000L);
        ResponseEntity<JsonNode> accepted = post(player, "/api/research/lab/conversions", Map.of("rp", 400_000));
        assertThat(accepted.getStatusCode().value()).isEqualTo(202);
        assertThat(accepted.getBody().get("expectedCash").asLong()).isEqualTo(400_000 * rate / 1000);
        String id = accepted.getBody().get("conversionId").asText();

        JsonNode done = awaitBody(player, "/api/research/lab/conversions/" + id, "the conversion to complete",
                b -> "COMPLETED".equals(b.get("status").asText()));
        assertThat(done.get("cash").asLong()).isEqualTo(400_000 * rate / 1000);
        List<JsonNode> commands = WALLET.commands(player);
        assertThat(commands).extracting(c -> c.get("payload").get("currency").asText())
                .containsExactly("RESEARCH_POINTS", "CASH");
        assertThat(commands).extracting(c -> c.get("payload").get("reason").asText())
                .containsOnly("lab.convert");

        ResponseEntity<JsonNode> again = post(player, "/api/research/lab/conversions", Map.of("rp", 400_000));
        assertThat(again.getStatusCode().value()).isEqualTo(409);
        assertThat(again.getBody().get("code").asText()).isEqualTo("research.lab_limit");
        ResponseEntity<JsonNode> foreign = get(UUID.randomUUID().toString(), "/api/research/lab/conversions/" + id);
        assertThat(foreign.getStatusCode().value()).isEqualTo(404);
    }

    // --- world, HTTP, Kafka and database helpers ------------------------------------------------------

    private synchronized void startWorldOnce() throws InterruptedException {
        if (worldStarted) {
            return;
        }
        Instant now = Instant.now();
        send(WORLD_EVENTS, "world-1", envelope("world.GameWorldStarted", "GameWorld", "world-1", now, """
                {"worldId":"world-1","gameEpoch":"2031-01-01T00:00:00Z","startedAt":"%s","speed":1}"""
                .formatted(now.minus(Duration.ofHours(1)))));
        await("the game clock to be cached", () -> count("SELECT count(*) FROM research.game_clock") == 1);
        worldStarted = true;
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

    static String token(String subject) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer(ISSUER)
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    HttpHeaders auth(String subject) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(subject));
        return headers;
    }

    ResponseEntity<JsonNode> get(String subject, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(auth(subject)), JsonNode.class);
    }

    ResponseEntity<JsonNode> post(String subject, String path, Object body) {
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, auth(subject)), JsonNode.class);
    }

    JsonNode awaitBody(String subject, String path, String what, Predicate<JsonNode> check) throws InterruptedException {
        JsonNode[] last = new JsonNode[1];
        await(what, () -> {
            ResponseEntity<JsonNode> response = get(subject, path);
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

    /** The player's events of one type on a topic, once at least {@code expected} have arrived. */
    static List<JsonNode> events(String topic, String key, String type, int expected) throws InterruptedException {
        List<JsonNode> events = new ArrayList<>();
        await(expected + " " + type + " of " + key, () -> {
            events.clear();
            readTopic(topic, Duration.ofSeconds(2), r -> key.equals(r.key())).stream()
                    .map(r -> json(r.value()))
                    .filter(e -> type.equals(e.get("eventType").asText()))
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

    /**
     * Plays wallet-service on {@code wallet.wallet.commands.v1}: debits are answered by balance per currency
     * (10,000,000 R$ and no cash by default), credits are always credited. Silenced players get no answer.
     */
    static class FakeWallet implements Runnable {
        private final Map<String, Long> balances = new ConcurrentHashMap<>();
        private final Set<String> silent = ConcurrentHashMap.newKeySet();
        private final Map<String, List<JsonNode>> commands = new ConcurrentHashMap<>();
        private volatile KafkaProducer<String, String> producer;
        private volatile String bootstrap;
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
            thread = new Thread(this, "fake-wallet");
            thread.setDaemon(true);
            thread.start();
        }

        void setBalance(String player, String currency, long amount) { balances.put(player + ":" + currency, amount); }
        long balance(String player, String currency) {
            return balances.getOrDefault(player + ":" + currency, "RESEARCH_POINTS".equals(currency) ? 10_000_000L : 0L);
        }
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
                while (true) {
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
            String currency = p.get("currency").asText();
            long amount = p.get("amount").asLong();
            String requestId = p.get("requestId").asText();
            if ("wallet.CreditRequested".equals(command.get("eventType").asText())) {
                setBalance(player, currency, balance(player, currency) + amount);
                answer(player, "wallet.WalletCredited", requestId, currency, amount, null);
            } else if (balance(player, currency) >= amount) {
                setBalance(player, currency, balance(player, currency) - amount);
                answer(player, "wallet.WalletDebited", requestId, currency, amount, null);
            } else {
                answer(player, "wallet.WalletDebitRejected", requestId, currency, amount, "wallet.insufficient_funds");
            }
        }

        /** An answer in wallet-service's published language (ADR 0006). */
        void answer(String player, String type, String requestId, String currency, long amount, String rejectionCode) {
            String payload = """
                    {"playerId":"%s","requestId":"%s","currency":"%s","amount":%d,"reason":"any",
                     "balances":{"CASH":%d,"CREDITS":0,"PRESTIGE":0,"RESEARCH_POINTS":%d}%s}"""
                    .formatted(player, requestId, currency, amount, balance(player, "CASH"),
                            balance(player, "RESEARCH_POINTS"),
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
