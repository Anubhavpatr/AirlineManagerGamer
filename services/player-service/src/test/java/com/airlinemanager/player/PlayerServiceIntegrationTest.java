package com.airlinemanager.player;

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
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + PlayerServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms"
})
class PlayerServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String IDENTITY_TOPIC = "identity.user.events.v1";
    static final String DLT = "identity.user.events.v1.player-service.dlt";
    static final String PLAYER_TOPIC = "player.player.events.v1";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=player");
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
        return http.exchange("/api/players/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    ResponseEntity<JsonNode> putProfile(String token, String displayName) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange("/api/players/me/profile", HttpMethod.PUT,
                new HttpEntity<>(Map.of("displayName", displayName), headers), JsonNode.class);
    }

    String userRegistered(UUID eventId, String userId, String username, int version) {
        return """
                {"eventId":"%s","eventType":"identity.UserRegistered","eventVersion":%d,
                 "aggregateType":"UserAccount","aggregateId":"%s","occurredAt":"2026-12-11T04:14:51Z",
                 "producer":"auth-service","futureField":"ignored",
                 "payload":{"userId":"%s","username":"%s","email":"%s@example.com"}}
                """.formatted(eventId, version, userId, userId, username, username);
    }

    void send(String topic, String key, String value) throws Exception {
        kafka.send(topic, key, value).get();
    }

    JsonNode awaitPlayer(String userId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> response = getMe(token(userId));
            if (response.getStatusCode() == HttpStatus.OK) {
                return response.getBody();
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Player " + userId + " was not created within 30 s");
    }

    /** Reads the topic from the beginning for {@code wait}, returning every record matching {@code filter}. */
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
    void userRegisteredCreatesExactlyOnePlayerDespiteDuplicatesAndRepeats() throws Exception {
        String userId = UUID.randomUUID().toString();
        UUID eventId = UUID.randomUUID();
        String event = userRegistered(eventId, userId, "pilot1", 1);

        send(IDENTITY_TOPIC, userId, event);
        send(IDENTITY_TOPIC, userId, event);                                              // duplicate delivery
        send(IDENTITY_TOPIC, userId, userRegistered(UUID.randomUUID(), userId, "pilot1", 1)); // new id, same user

        JsonNode player = awaitPlayer(userId);
        assertThat(player.get("id").asText()).isEqualTo(userId);
        assertThat(player.get("displayName").asText()).isEqualTo("pilot1");
        assertThat(player.get("rank").asInt()).isEqualTo(1);
        assertThat(player.get("avatarUrl").isNull()).isTrue();

        List<ConsumerRecord<String, String>> created = readTopic(PLAYER_TOPIC, Duration.ofSeconds(6),
                r -> userId.equals(r.key()) && json(r.value()).get("eventType").asText().equals("player.PlayerCreated"));
        assertThat(created).hasSize(1);
        JsonNode envelope = json(created.get(0).value());
        assertThat(envelope.get("producer").asText()).isEqualTo("player-service");
        assertThat(envelope.at("/payload/playerId").asText()).isEqualTo(userId);
        assertThat(envelope.at("/payload/displayName").asText()).isEqualTo("pilot1");
        assertThat(envelope.at("/payload/rank").asInt()).isEqualTo(1);

        Long inboxRows = tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM player.processed_event WHERE event_id = CAST(:id AS uuid)")
                .setParameter("id", eventId.toString()).getSingleResult()).longValue());
        assertThat(inboxRows).isEqualTo(1);
    }

    @Test
    void everythingLivesInThePlayerSchemaNotPublic() {
        Object publicInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('public.processed_event') AS text)").getSingleResult());
        Object playerInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('player.processed_event') AS text)").getSingleResult());
        assertThat(publicInbox).isNull();
        assertThat(playerInbox).isNotNull();
    }

    @Test
    void unprocessableRecordsGoToTheDeadLetterTopic() throws Exception {
        String badJsonKey = "bad-" + UUID.randomUUID();
        String v2Key = "v2-" + UUID.randomUUID();
        String badValueKey = "bad-value-" + UUID.randomUUID();

        send(IDENTITY_TOPIC, badJsonKey, "this is not json");
        send(IDENTITY_TOPIC, v2Key, userRegistered(UUID.randomUUID(), UUID.randomUUID().toString(), "pilot2", 2));
        send(IDENTITY_TOPIC, badValueKey, userRegistered(UUID.randomUUID(), "not-a-uuid", "pilot3", 1));

        List<ConsumerRecord<String, String>> dead = readTopic(DLT, Duration.ofSeconds(10),
                r -> List.of(badJsonKey, v2Key, badValueKey).contains(r.key()));
        assertThat(dead).extracting(ConsumerRecord::key).containsExactlyInAnyOrder(badJsonKey, v2Key, badValueKey);

        // The listener is still alive after the poison records.
        String userId = UUID.randomUUID().toString();
        send(IDENTITY_TOPIC, userId, userRegistered(UUID.randomUUID(), userId, "survivor", 1));
        assertThat(awaitPlayer(userId).get("displayName").asText()).isEqualTo("survivor");
    }

    @Test
    void concurrentProfileUpdatesAllSucceedUnderThePessimisticLock() throws Exception {
        String userId = UUID.randomUUID().toString();
        send(IDENTITY_TOPIC, userId, userRegistered(UUID.randomUUID(), userId, "racer", 1));
        awaitPlayer(userId);

        List<CompletableFuture<HttpStatus>> calls = IntStream.range(0, 10)
                .mapToObj(i -> CompletableFuture.supplyAsync(() ->
                        (HttpStatus) putProfile(token(userId), "Captain " + i).getStatusCode()))
                .toList();

        assertThat(calls.stream().map(CompletableFuture::join).toList()).containsOnly(HttpStatus.OK);
        List<ConsumerRecord<String, String>> updates = readTopic(PLAYER_TOPIC, Duration.ofSeconds(6),
                r -> userId.equals(r.key())
                        && json(r.value()).get("eventType").asText().equals("player.PlayerProfileUpdated"));
        assertThat(updates).hasSize(10);
        String last = json(updates.get(9).value()).at("/payload/displayName").asText();
        assertThat(getMe(token(userId)).getBody().get("displayName").asText()).isEqualTo(last);
    }

    @Test
    void tokensWithAWrongKeyOrIssuerAreRejected() {
        String userId = UUID.randomUUID().toString();

        assertThat(getMe(token(userId, "some-other-secret-some-other-secret-1234", ISSUER)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(userId, SECRET, "someone-else")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(userId)).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
