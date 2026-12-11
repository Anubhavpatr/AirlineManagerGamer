package com.airlinemanager.homeview;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + HomeViewServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms"
})
class HomeViewServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final String WALLET_TOPIC = "wallet.wallet.events.v1";
    static final String PLAYER_DLT = "player.player.events.v1.home-view-service.dlt";
    static final String WALLET_DLT = "wallet.wallet.events.v1.home-view-service.dlt";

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

    @Autowired TestRestTemplate http;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    final ObjectMapper mapper = new ObjectMapper();

    // --- helpers -------------------------------------------------------------------------------

    static String token(String subject, String secret, String issuer) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer(issuer)
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    static String token(String subject) {
        return token(subject, SECRET, ISSUER);
    }

    ResponseEntity<JsonNode> getMe(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange("/api/home/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    static String envelope(String eventType, String aggregateType, String id, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"%s","aggregateId":"%s",
                 "occurredAt":"%s","producer":"test","futureField":"ignored","payload":%s}
                """.formatted(UUID.randomUUID(), eventType, aggregateType, id, occurredAt, payload);
    }

    static String playerCreated(String id, String name, Instant at) {
        return envelope("player.PlayerCreated", "Player", id, at,
                "{\"playerId\":\"%s\",\"displayName\":\"%s\",\"avatarUrl\":null,\"rank\":1}".formatted(id, name));
    }

    static String profileUpdated(String id, String name, Instant at) {
        return envelope("player.PlayerProfileUpdated", "Player", id, at,
                "{\"playerId\":\"%s\",\"displayName\":\"%s\",\"avatarUrl\":\"https://cdn.example.com/a.png\"}"
                        .formatted(id, name));
    }

    static String walletOpened(String id, long cash, Instant at) {
        return envelope("wallet.WalletOpened", "Wallet", id, at,
                ("{\"playerId\":\"%s\",\"balances\":{\"CASH\":%d,\"CREDITS\":100,\"PRESTIGE\":0,"
                        + "\"RESEARCH_POINTS\":0,\"FUTURE_CURRENCY\":7}}").formatted(id, cash));
    }

    void send(String topic, String key, String value) throws Exception {
        kafka.send(topic, key, value).get();
    }

    /** Polls /me until {@code ready} holds for the body. */
    JsonNode awaitDashboard(String playerId, java.util.function.Predicate<JsonNode> ready) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> response = getMe(token(playerId));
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

    static boolean complete(JsonNode body) {
        return !body.get("player").isNull() && !body.get("wallet").isNull();
    }

    List<ConsumerRecord<String, String>> readTopic(String topic, Duration wait,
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

    JsonNode json(String value) {
        try {
            return mapper.readTree(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // --- tests ---------------------------------------------------------------------------------

    @Test
    void playerAndWalletEventsBuildTheV1Dashboard() throws Exception {
        String id = UUID.randomUUID().toString();
        Instant t0 = Instant.parse("2026-12-11T04:14:51Z");

        assertThat(getMe(token(id)).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getMe(token(id)).getBody().get("code").asText()).isEqualTo("home.not_ready");

        String created = playerCreated(id, "pilot1", t0);
        send(PLAYER_TOPIC, id, created);
        send(PLAYER_TOPIC, id, created);                                       // duplicate delivery
        send(WALLET_TOPIC, id, walletOpened(id, 5_000_000, t0.plusMillis(5)));

        JsonNode body = awaitDashboard(id, HomeViewServiceIntegrationTest::complete);
        assertThat(body.at("/player/id").asText()).isEqualTo(id);
        assertThat(body.at("/player/displayName").asText()).isEqualTo("pilot1");
        assertThat(body.at("/player/rank").asInt()).isEqualTo(1);
        assertThat(body.at("/player/avatarUrl").isNull()).isTrue();
        assertThat(body.at("/wallet/cash").asLong()).isEqualTo(5_000_000);
        assertThat(body.at("/wallet/credits").asLong()).isEqualTo(100);
        assertThat(body.get("airline").isNull()).isTrue();
        assertThat(body.get("gameTime").isNull()).isTrue();
        assertThat(body.get("routes").isArray()).isTrue();
        assertThat(body.get("routes").size()).isZero();
        assertThat(body.at("/badges/tasks").asInt()).isZero();

        // A newer profile update applies; a replayed older one is ignored.
        send(PLAYER_TOPIC, id, profileUpdated(id, "Captain", t0.plusSeconds(10)));
        send(PLAYER_TOPIC, id, profileUpdated(id, "Stale", t0.plusSeconds(5)));
        send(PLAYER_TOPIC, id, playerCreated(id, "Marker", t0.plusSeconds(20)));   // last event, to know when done
        awaitDashboard(id, b -> b.at("/player/displayName").asText().equals("Marker"));

        String log = tx.execute(s -> String.valueOf(entityManager.createNativeQuery(
                "SELECT count(*) FROM home_view.processed_event").getSingleResult()));
        assertThat(Long.parseLong(log)).isGreaterThanOrEqualTo(5);
    }

    @Test
    void staleReplayDoesNotOverwriteNewerData() throws Exception {
        String id = UUID.randomUUID().toString();
        Instant t0 = Instant.parse("2026-12-11T04:14:51Z");

        send(PLAYER_TOPIC, id, playerCreated(id, "pilot1", t0));
        send(PLAYER_TOPIC, id, profileUpdated(id, "Captain", t0.plusSeconds(10)));
        awaitDashboard(id, b -> b.at("/player/displayName").asText().equals("Captain"));

        send(PLAYER_TOPIC, id, profileUpdated(id, "Stale", t0.plusSeconds(5)));
        send(WALLET_TOPIC, id, walletOpened(id, 42, t0));                    // marker on the other topic
        awaitDashboard(id, b -> !b.get("wallet").isNull());
        Thread.sleep(1_000);                                                 // let the player topic drain too

        JsonNode body = getMe(token(id)).getBody();
        assertThat(body.at("/player/displayName").asText()).isEqualTo("Captain");
        assertThat(body.at("/player/avatarUrl").asText()).isEqualTo("https://cdn.example.com/a.png");
    }

    @Test
    void concurrentPlayerAndWalletEventsForManyPlayersAllLand() throws Exception {
        List<String> ids = java.util.stream.IntStream.range(0, 20).mapToObj(i -> UUID.randomUUID().toString()).toList();
        Instant t0 = Instant.now();

        List<java.util.concurrent.CompletableFuture<?>> sends = new ArrayList<>();
        for (String id : ids) {
            sends.add(kafka.send(WALLET_TOPIC, id, walletOpened(id, 7, t0)));
            sends.add(kafka.send(PLAYER_TOPIC, id, playerCreated(id, "p-" + id.substring(0, 8), t0)));
        }
        java.util.concurrent.CompletableFuture.allOf(sends.toArray(java.util.concurrent.CompletableFuture[]::new)).get();

        for (String id : ids) {
            JsonNode body = awaitDashboard(id, HomeViewServiceIntegrationTest::complete);
            assertThat(body.at("/wallet/cash").asLong()).isEqualTo(7);
            assertThat(body.at("/player/displayName").asText()).isEqualTo("p-" + id.substring(0, 8));
        }
    }

    @Test
    void unprocessableRecordsGoToTheDeadLetterTopics() throws Exception {
        String badPlayer = "bad-" + UUID.randomUUID();
        String badWallet = "bad-" + UUID.randomUUID();
        String missingCurrency = "missing-" + UUID.randomUUID();

        send(PLAYER_TOPIC, badPlayer, "this is not json");
        send(WALLET_TOPIC, badWallet, "{\"eventType\":\"wallet.WalletOpened\",\"eventVersion\":2}");
        send(WALLET_TOPIC, missingCurrency, envelope("wallet.WalletOpened", "Wallet", missingCurrency, Instant.now(),
                "{\"playerId\":\"" + UUID.randomUUID() + "\",\"balances\":{\"CASH\":1}}"));

        assertThat(readTopic(PLAYER_DLT, Duration.ofSeconds(8), r -> badPlayer.equals(r.key()))).hasSize(1);
        assertThat(readTopic(WALLET_DLT, Duration.ofSeconds(8),
                r -> List.of(badWallet, missingCurrency).contains(r.key()))).hasSize(2);

        String id = UUID.randomUUID().toString();
        send(PLAYER_TOPIC, id, playerCreated(id, "survivor", Instant.now()));
        assertThat(awaitDashboard(id, b -> !b.get("player").isNull()).at("/player/displayName").asText())
                .isEqualTo("survivor");
    }

    @Test
    void everythingLivesInTheHomeViewSchemaNotPublic() {
        Object publicInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('public.processed_event') AS text)").getSingleResult());
        Object ownInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('home_view.processed_event') AS text)").getSingleResult());
        assertThat(publicInbox).isNull();
        assertThat(ownInbox).isNotNull();
    }

    @Test
    void tokensWithAWrongKeyOrIssuerAreRejected() {
        String id = UUID.randomUUID().toString();

        assertThat(getMe(token(id, "some-other-secret-some-other-secret-1234", ISSUER)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(id, SECRET, "someone-else")).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
