package com.airlinemanager.progression;

import com.airlinemanager.progression.application.port.in.BuildRankingUseCase;
import com.airlinemanager.progression.application.port.in.PublishRanksUseCase;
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
 * Round 9 brief, "Tests CI must run" (Testcontainers): standing through Kafka from round 7, 8 and 9 operations
 * payloads; research points and an allocation; two ranking builders and two publishers on the same snapshot
 * build it once and publish each entry once. Real Postgres and Kafka; the jobs' schedules are off (the tests run
 * the use cases by hand, concurrently). Game time: the world starts once at speed 1, {@link OffsetClock} moves it.
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + ProgressionIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms",
        "app.progression.scheduling.enabled=false"
})
class ProgressionIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String RESULT_EVENTS = "operations.result.events.v1";
    static final String WORLD_EVENTS = "world.world.events.v1";
    static final String PLAYER_EVENTS = "player.player.events.v1";
    static final String RESEARCH_EVENTS = "research.research.events.v1";
    static final String STANDING_EVENTS = "progression.standing.events.v1";
    static final Instant GAME_EPOCH = Instant.parse("2031-01-01T00:00:00Z");
    static final LocalDate EPOCH_DAY = LocalDate.parse("2031-01-01");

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
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=progression");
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
        NewTopic resultEventsTopic() {
            return TopicBuilder.name(RESULT_EVENTS).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic worldEventsTopic() {
            return TopicBuilder.name(WORLD_EVENTS).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic playerEventsTopic() {
            return TopicBuilder.name(PLAYER_EVENTS).partitions(3).replicas(1).build();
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
    @Autowired BuildRankingUseCase buildRanking;
    @Autowired PublishRanksUseCase publishRanks;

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
        await("the game clock to be cached", () -> count("SELECT count(*) FROM progression.game_clock") == 1);
        worldStarted = true;
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void standingFromRound7Round8AndRound9Payloads() throws InterruptedException {
        String player = UUID.randomUUID().toString();
        // round 7/8 settled: profit only
        send(RESULT_EVENTS, player, envelope("operations.DailyResultSettled", player, Instant.now(), """
                {"playerId":"%s","gameDay":"2031-01-01","revenue":40000,"costs":5000,"profit":35000,"passengers":200,
                 "routes":1}""".formatted(player)));
        // round 7/8 unpaid: amount only
        send(RESULT_EVENTS, player, envelope("operations.DailyResultUnpaid", player, Instant.now(), """
                {"playerId":"%s","gameDay":"2031-01-02","amount":7000,"reason":"wallet.insufficient_funds"}"""
                .formatted(player)));
        // round 9 settled: structuralProfit
        send(RESULT_EVENTS, player, envelope("operations.DailyResultSettled", player, Instant.now(), """
                {"playerId":"%s","gameDay":"2031-01-03","revenue":200000,"costs":50000,"profit":150000,"passengers":900,
                 "routes":3,"loanCharges":3000,"structuralProfit":147000}""".formatted(player)));
        JsonNode standing = awaitBody(player, "/api/progression/standing", "three days recorded",
                b -> "2031-01-03".equals(b.path("gameDay").asText()) && b.path("days").size() == 7
                        && b.path("days").get(4).path("recorded").asBoolean());
        assertThat(standing.path("days").get(4).path("structuralProfit").asLong()).isEqualTo(35_000);
        assertThat(standing.path("days").get(5).path("structuralProfit").asLong()).isEqualTo(-7_000);
        assertThat(standing.path("days").get(6).path("structuralProfit").asLong()).isEqualTo(147_000);
        assertThat(standing.path("sevenDayAverage").asLong()).isEqualTo(25_000); // 175,000 / 7
        assertThat(standing.path("stars").asInt()).isEqualTo(2);
        assertThat(standing.path("tier").asText()).isEqualTo("REGIONAL");

        List<JsonNode> events = events(STANDING_EVENTS, player, "progression.StarsChanged", 2);
        assertThat(events.get(0).path("payload").path("previousStars").isNull()).isTrue();
        assertThat(events.get(events.size() - 1).path("payload").path("stars").asInt()).isEqualTo(2);

        // a round 9 redelivery of the round 7 day replaces the derived value
        send(RESULT_EVENTS, player, envelope("operations.DailyResultSettled", player, Instant.now(), """
                {"playerId":"%s","gameDay":"2031-01-01","profit":35000,"loanCharges":0,"structuralProfit":34000}"""
                .formatted(player)));
        awaitBody(player, "/api/progression/standing", "the replaced day",
                b -> b.path("days").get(4).path("structuralProfit").asLong() == 34_000);
    }

    @Test
    void researchPointsAndAnAllocation() throws InterruptedException {
        String player = UUID.randomUUID().toString();
        String research = """
                {"playerId":"%s","researchId":"GEN-BONUS-1","track":"GENERAL","level":1,"completedAt":"%s",
                 "effects":[{"kind":"CHARACTERISTIC_POINTS","ref":null,"value":50}]}""".formatted(player, Instant.now());
        send(RESEARCH_EVENTS, player, envelope("research.ResearchCompleted", player, Instant.now(), research));
        send(RESEARCH_EVENTS, player, envelope("research.ResearchCompleted", player, Instant.now(), research));
        awaitBody(player, "/api/progression/characteristic-points", "the grant",
                b -> b.path("unallocated").asLong() == 50);
        await("both deliveries processed", () -> count(
                "SELECT count(*) FROM progression.processed_event WHERE consumer = 'progression-service'") >= 2);
        assertThat(get(player, "/api/progression/characteristic-points").getBody().path("unallocated").asLong())
                .isEqualTo(50);

        ResponseEntity<JsonNode> ok = post(player, "/api/progression/characteristic-points",
                Map.of("characteristic", "COMFORT", "points", 30));
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(ok.getBody().path("allocated").path("COMFORT").asInt()).isEqualTo(30);
        assertThat(ok.getBody().path("unallocated").asLong()).isEqualTo(20);
        ResponseEntity<JsonNode> tooMany = post(player, "/api/progression/characteristic-points",
                Map.of("characteristic", "COMFORT", "points", 30));
        assertThat(tooMany.getStatusCode().value()).isEqualTo(409);
        assertThat(tooMany.getBody().path("code").asText()).isEqualTo("progression.points_unavailable");

        JsonNode event = events(STANDING_EVENTS, player, "progression.CharacteristicPointsAllocated", 1).get(0);
        assertThat(event.path("payload").path("total").asInt()).isEqualTo(30);
        assertThat(event.path("payload").path("unallocated").asLong()).isEqualTo(20);
    }

    @Test
    void twoBuildersAndTwoPublishersMakeOneSnapshotAndOneEventPerEntry() throws Exception {
        List<String> players = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            String player = UUID.randomUUID().toString();
            players.add(player);
            send(RESULT_EVENTS, player, envelope("operations.DailyResultSettled", player, Instant.now(), """
                    {"playerId":"%s","gameDay":"2031-01-01","profit":%d,"structuralProfit":%d}"""
                    .formatted(player, i * 7_000, i * 7_000)));
            send(PLAYER_EVENTS, player, envelope("player.PlayerCreated", player, Instant.now(), """
                    {"playerId":"%s","displayName":"Airline %d","avatarUrl":null,"rank":1}""".formatted(player, i)));
        }
        await("30 standings", () -> count("SELECT count(*) FROM progression.standing_day WHERE game_day = '2031-01-01'"
                + " AND structural") >= 30);
        clock.advance(Duration.ofDays(1)); // 2031-01-01 has ended
        List<Callable<Object>> builders = List.of(buildRanking::buildNext, buildRanking::buildNext,
                buildRanking::buildNext, buildRanking::buildNext);
        inParallel(builders);
        assertThat(count("SELECT count(*) FROM progression.ranking_snapshot WHERE game_day = '2031-01-01'")).isEqualTo(1);
        long entries = count("SELECT count(*) FROM progression.ranking_entry WHERE game_day = '2031-01-01'");
        assertThat(entries).isGreaterThanOrEqualTo(30);

        List<Callable<Object>> publishers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            publishers.add(() -> {
                int n;
                do {
                    n = publishRanks.publishBatch(PublishRanksUseCase.MAX_BATCH);
                } while (n > 0);
                return null;
            });
        }
        inParallel(publishers);
        assertThat(count("SELECT count(*) FROM progression.ranking_entry WHERE NOT published")).isZero();
        assertThat(count("SELECT count(*) FROM progression.outbox_event WHERE event_type = 'progression.RankRecorded'"
                + " AND payload->>'gameDay' = '2031-01-01'")).isEqualTo(entries);

        String best = players.get(29);
        JsonNode rank = events(STANDING_EVENTS, best, "progression.RankRecorded", 1).get(0);
        assertThat(rank.path("payload").path("position").asInt()).isEqualTo(1);
        assertThat(rank.path("payload").path("previousPosition").isNull()).isTrue();
        assertThat(rank.path("payload").path("players").asLong()).isEqualTo(entries);

        JsonNode page = get(best, "/api/progression/ranking?page=0").getBody();
        assertThat(page.path("gameDay").asText()).isEqualTo("2031-01-01");
        assertThat(page.path("entries").get(0).path("displayName").asText()).isEqualTo("Airline 29");
        assertThat(page.path("me").path("position").asInt()).isEqualTo(1);
        assertThat(get(best, "/api/progression/ranking?tier=GOLD").getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void theMigrationIsTheOnlyOneAndTheCursorRowExists() {
        Flyway flyway = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()).schemas("progression").load();
        // The row "<< Flyway Schema Creation >>" is listed too and has no version.
        assertThat(flyway.info().applied()).filteredOn(m -> m.getVersion() != null)
                .extracting(m -> m.getVersion().getVersion()).containsExactly("1");
        assertThat(count("SELECT count(*) FROM progression.ranking_cursor WHERE id = 1")).isEqualTo(1);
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
