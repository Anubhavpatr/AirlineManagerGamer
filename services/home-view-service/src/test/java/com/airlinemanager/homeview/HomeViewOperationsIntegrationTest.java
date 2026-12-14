package com.airlinemanager.homeview;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code operations.result.events.v1} → {@code home_operations} → {@code operations} in
 * GET /api/home/me (ADR 0023). Operations-service is built in parallel, so the envelopes are written
 * here from the frozen event table of the round 7 brief (key = playerId). Every scenario ends with a
 * "sentinel" event on the same key: once Home shows it, everything sent before it has been consumed.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + HomeViewOperationsIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms"
})
class HomeViewOperationsIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String RESULT_TOPIC = "operations.result.events.v1";
    static final String RESULT_DLT = "operations.result.events.v1.home-view-service.dlt";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final String STANDING_TOPIC = "progression.standing.events.v1";
    static final Instant T0 = Instant.parse("2026-12-12T04:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=home_view");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    /** The source topic, which operations-service owns and declares in a real deployment. */
    @TestConfiguration
    static class TestTopics {
        @Bean
        NewTopic operationsResultTopic() {
            return TopicBuilder.name(RESULT_TOPIC).partitions(3).replicas(1).build();
        }

        /** Round 9: owned by progression-service. */
        @Bean
        NewTopic progressionStandingTopic() {
            return TopicBuilder.name(STANDING_TOPIC).partitions(3).replicas(1).build();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    static String token(String subject) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer("airline-manager-auth")
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    static String envelope(UUID eventId, String eventType, String playerId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"DailyResult","aggregateId":"%s",
                 "occurredAt":"%s","producer":"operations-service","payload":%s}
                """.formatted(eventId, eventType, playerId, occurredAt, payload);
    }

    /** {@code operations.DailyResultSettled} v1: playerId, gameDay, revenue, costs, profit, passengers, routes. */
    static String settled(UUID eventId, String playerId, String gameDay, long revenue, long costs, Instant at) {
        return envelope(eventId, "operations.DailyResultSettled", playerId, at, """
                {"playerId":"%s","gameDay":"%s","revenue":%d,"costs":%d,"profit":%d,"passengers":812,"routes":2}"""
                .formatted(playerId, gameDay, revenue, costs, revenue - costs));
    }

    static String settled(String playerId, String gameDay, long revenue, long costs, Instant at) {
        return settled(UUID.randomUUID(), playerId, gameDay, revenue, costs, at);
    }

    /** {@code operations.DailyResultUnpaid} v1: playerId, gameDay, amount, reason. */
    static String unpaid(String playerId, String gameDay, long amount, Instant at) {
        return envelope(UUID.randomUUID(), "operations.DailyResultUnpaid", playerId, at, """
                {"playerId":"%s","gameDay":"%s","amount":%d,"reason":"wallet.insufficient_funds"}"""
                .formatted(playerId, gameDay, amount));
    }

    static String playerCreated(String id) {
        return """
                {"eventId":"%s","eventType":"player.PlayerCreated","eventVersion":1,"aggregateType":"Player",
                 "aggregateId":"%s","occurredAt":"%s","producer":"test",
                 "payload":{"playerId":"%s","displayName":"pilot1","avatarUrl":null,"rank":1}}
                """.formatted(UUID.randomUUID(), id, Instant.now(), id);
    }

    void send(String topic, String key, String value) throws Exception {
        kafka.send(topic, key, value).get();
    }

    ResponseEntity<JsonNode> getHome(String playerId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token(playerId));
        return http.exchange("/api/home/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    JsonNode awaitDashboard(String playerId, Predicate<JsonNode> ready) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> response = getHome(playerId);
            if (response.getStatusCode() == HttpStatus.OK) {
                last = response.getBody();
                if (ready.test(last)) {
                    return last;
                }
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Dashboard of " + playerId + " not as expected within 30 s; last: " + last);
    }

    static Predicate<JsonNode> day(String gameDay) {
        return b -> b.hasNonNull("operations") && gameDay.equals(b.get("operations").get("gameDay").asText());
    }

    String newPlayer() throws Exception {
        String player = UUID.randomUUID().toString();
        send(PLAYER_TOPIC, player, playerCreated(player));
        awaitDashboard(player, b -> !b.get("player").isNull());
        return player;
    }

    List<ConsumerRecord<String, String>> readTopic(String topic, Duration wait, Predicate<String> keyFilter) {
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
                    if (keyFilter.test(r.key())) {
                        matches.add(r);
                    }
                });
            }
            return matches;
        }
    }

    @Test
    void operationsIsNullUntilTheFirstResultThenShowsTheSettledDay() throws Exception {
        String player = newPlayer();
        JsonNode before = getHome(player).getBody();
        assertThat(before.has("operations")).isTrue();
        assertThat(before.get("operations").isNull()).isTrue();

        send(RESULT_TOPIC, player, settled(player, "2066-09-11", 120_500, 98_250, T0));

        JsonNode o = awaitDashboard(player, day("2066-09-11")).get("operations");
        assertThat(o.size()).isEqualTo(6); // round 9 adds lastSevenDays
        assertThat(o.get("lastSevenDays")).hasSize(1);
        assertThat(o.get("lastSevenDays").get(0).get("structuralProfit").isNull()).isTrue();
        assertThat(o.get("revenue").asLong()).isEqualTo(120_500);
        assertThat(o.get("costs").asLong()).isEqualTo(98_250);
        assertThat(o.get("profit").asLong()).isEqualTo(22_250);
        assertThat(o.get("unpaid").asBoolean()).isFalse();
        assertThat(storedRow(player)).containsEntry("unpaid", false);
    }

    @Test
    void anUnpaidDayThenAStaleOlderDayAndADuplicate() throws Exception {
        String player = newPlayer();
        UUID settledId = UUID.randomUUID();
        send(RESULT_TOPIC, player, settled(settledId, player, "2066-09-11", 50_000, 40_000, T0));
        awaitDashboard(player, day("2066-09-11"));

        send(RESULT_TOPIC, player, unpaid(player, "2066-09-12", 4_100, T0.plusSeconds(60)));
        // An older game day arriving later (catch-up) and a redelivery of the first event: the block ignores both
        // (round 9: the older day still fills lastSevenDays).
        send(RESULT_TOPIC, player, settled(player, "2066-09-10", 1, 1, T0.plusSeconds(120)));
        send(RESULT_TOPIC, player, settled(settledId, player, "2066-09-11", 50_000, 40_000, T0));
        // Sentinel: an unpaid event for the same day 12 that occurred later.
        send(RESULT_TOPIC, player, unpaid(player, "2066-09-12", 4_200, T0.plusSeconds(180)));

        JsonNode o = awaitDashboard(player, b -> b.hasNonNull("operations")
                && b.get("operations").get("profit").asLong() == -4_200).get("operations");
        assertThat(o.get("gameDay").asText()).isEqualTo("2066-09-12");
        assertThat(o.get("unpaid").asBoolean()).isTrue();
        assertThat(o.get("revenue").isNull()).isTrue();
        assertThat(o.get("costs").isNull()).isTrue();
        assertThat(o.get("lastSevenDays")).extracting(d -> d.get("gameDay").asText())
                .containsExactly("2066-09-10", "2066-09-11", "2066-09-12");
    }

    @Test
    void round9FieldsFillTheStripAndTheUnpaidFigures() throws Exception {
        String player = newPlayer();
        send(RESULT_TOPIC, player, envelope(UUID.randomUUID(), "operations.DailyResultSettled", player, T0, """
                {"playerId":"%s","gameDay":"2066-09-11","revenue":26000,"costs":9200,"profit":16800,"passengers":200,
                 "routes":1,"loanCharges":1815,"structuralProfit":14985}""".formatted(player)));
        send(RESULT_TOPIC, player, envelope(UUID.randomUUID(), "operations.DailyResultUnpaid", player,
                T0.plusSeconds(60), """
                {"playerId":"%s","gameDay":"2066-09-12","amount":4200,"reason":"wallet.insufficient_funds",
                 "profit":-3000,"revenue":1000,"costs":4000,"loanCharges":1815,"structuralProfit":-4815}"""
                        .formatted(player)));
        JsonNode o = awaitDashboard(player, day("2066-09-12")).get("operations");
        assertThat(o.get("unpaid").asBoolean()).isTrue();
        assertThat(o.get("revenue").asLong()).isEqualTo(1_000);
        assertThat(o.get("costs").asLong()).isEqualTo(4_000);
        assertThat(o.get("profit").asLong()).isEqualTo(-3_000);
        JsonNode days = o.get("lastSevenDays");
        assertThat(days).hasSize(2);
        assertThat(days.get(0).get("structuralProfit").asLong()).isEqualTo(14_985);
        assertThat(days.get(1).get("profit").asLong()).isEqualTo(-3_000);
        assertThat(days.get(1).get("structuralProfit").asLong()).isEqualTo(-4_815);
    }

    @Test
    void standingIsNullUntilTheFirstProgressionEventThenShowsStarsAndRank() throws Exception {
        String player = newPlayer();
        assertThat(getHome(player).getBody().get("standing").isNull()).isTrue();

        send(STANDING_TOPIC, player, envelope(UUID.randomUUID(), "progression.StarsChanged", player, T0, """
                {"playerId":"%s","gameDay":"2066-09-11","stars":1,"previousStars":null,"tier":"REGIONAL",
                 "sevenDayAverage":5000}""".formatted(player)));
        JsonNode first = awaitDashboard(player, b -> b.hasNonNull("standing")).get("standing");
        assertThat(first.get("stars").asInt()).isEqualTo(1);
        assertThat(first.get("position").isNull()).isTrue();
        assertThat(first.get("players").isNull()).isTrue();

        send(STANDING_TOPIC, player, envelope(UUID.randomUUID(), "progression.RankRecorded", player,
                T0.plusSeconds(30), """
                {"playerId":"%s","gameDay":"2066-09-11","position":3,"previousPosition":null,"players":12,
                 "sevenDayAverage":5000,"stars":1,"tier":"REGIONAL"}""".formatted(player)));
        send(STANDING_TOPIC, player, envelope(UUID.randomUUID(), "progression.StarsChanged", player,
                T0.plusSeconds(60), """
                {"playerId":"%s","gameDay":"2066-09-12","stars":2,"previousStars":1,"tier":"REGIONAL",
                 "sevenDayAverage":20000}""".formatted(player)));
        JsonNode s = awaitDashboard(player, b -> b.hasNonNull("standing") && b.get("standing").get("stars").asInt() == 2
                && !b.get("standing").get("position").isNull()).get("standing");
        assertThat(s.get("gameDay").asText()).isEqualTo("2066-09-12");
        assertThat(s.get("position").asInt()).isEqualTo(3);
        assertThat(s.get("players").asInt()).isEqualTo(12);
        assertThat(s.get("positions")).hasSize(1);
    }

    @Test
    void malformedResultEventsGoToTheDlt() throws Exception {
        String player = newPlayer();
        send(RESULT_TOPIC, player, envelope(UUID.randomUUID(), "operations.DailyResultSettled", player, T0,
                "{\"playerId\":\"" + player + "\",\"gameDay\":\"not-a-day\",\"revenue\":1,\"costs\":1,\"profit\":0}"));
        send(RESULT_TOPIC, player, unpaid(player, "2066-09-11", -5, T0));
        send(RESULT_TOPIC, player, settled(player, "2066-09-11", 10, 4, T0));

        JsonNode o = awaitDashboard(player, day("2066-09-11")).get("operations");
        assertThat(o.get("profit").asLong()).isEqualTo(6);
        assertThat(readTopic(RESULT_DLT, Duration.ofSeconds(8), player::equals)).hasSize(2);
    }

    Map<String, Object> storedRow(String player) {
        Object[] row = tx.execute(s -> (Object[]) entityManager.createNativeQuery(
                        "SELECT game_day, unpaid FROM home_view.home_operations WHERE player_id = CAST(:id AS uuid)")
                .setParameter("id", player).getSingleResult());
        return Map.of("gameDay", String.valueOf(row[0]), "unpaid", row[1]);
    }
}
