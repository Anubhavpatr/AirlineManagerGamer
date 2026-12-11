package com.airlinemanager.wallet;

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

/** Starting balances come from the real application.yml (placeholder values in ADR 0003). */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + WalletServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms"
})
class WalletServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final String DLT = "player.player.events.v1.wallet-service.dlt";
    static final String WALLET_TOPIC = "wallet.wallet.events.v1";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=wallet");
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
        return http.exchange("/api/wallets/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    static String playerEvent(UUID eventId, String eventType, int version, String playerId) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,
                 "aggregateType":"Player","aggregateId":"%s","occurredAt":"2026-12-11T04:14:51Z",
                 "producer":"player-service","futureField":"ignored",
                 "payload":{"playerId":"%s","displayName":"pilot1","avatarUrl":null,"rank":1}}
                """.formatted(eventId, eventType, version, playerId, playerId);
    }

    static String playerCreated(UUID eventId, String playerId) {
        return playerEvent(eventId, "player.PlayerCreated", 1, playerId);
    }

    void send(String topic, String key, String value) throws Exception {
        kafka.send(topic, key, value).get();
    }

    JsonNode awaitWallet(String playerId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> response = getMe(token(playerId));
            if (response.getStatusCode() == HttpStatus.OK) {
                return response.getBody();
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Wallet for " + playerId + " was not opened within 30 s");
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
    void playerCreatedOpensExactlyOneWalletWithStartingBalances() throws Exception {
        String playerId = UUID.randomUUID().toString();
        UUID eventId = UUID.randomUUID();

        send(PLAYER_TOPIC, playerId, playerCreated(eventId, playerId));
        send(PLAYER_TOPIC, playerId, playerCreated(eventId, playerId));                    // duplicate delivery
        send(PLAYER_TOPIC, playerId, playerCreated(UUID.randomUUID(), playerId));          // new id, same player
        send(PLAYER_TOPIC, playerId, playerEvent(UUID.randomUUID(), "player.PlayerProfileUpdated", 1, playerId));

        JsonNode wallet = awaitWallet(playerId);
        assertThat(wallet.get("playerId").asText()).isEqualTo(playerId);
        assertThat(wallet.get("cash").asLong()).isEqualTo(5_000_000);
        assertThat(wallet.get("credits").asLong()).isEqualTo(100);
        assertThat(wallet.get("prestige").asLong()).isZero();
        assertThat(wallet.get("researchPoints").asLong()).isZero();

        List<ConsumerRecord<String, String>> opened = readTopic(WALLET_TOPIC, Duration.ofSeconds(6),
                r -> playerId.equals(r.key()));
        assertThat(opened).hasSize(1);
        JsonNode envelope = json(opened.get(0).value());
        assertThat(envelope.get("eventType").asText()).isEqualTo("wallet.WalletOpened");
        assertThat(envelope.get("producer").asText()).isEqualTo("wallet-service");
        assertThat(envelope.at("/payload/playerId").asText()).isEqualTo(playerId);
        assertThat(envelope.at("/payload/balances/CASH").asLong()).isEqualTo(5_000_000);
        assertThat(envelope.at("/payload/balances/CREDITS").asLong()).isEqualTo(100);
        assertThat(envelope.at("/payload/balances").size()).isEqualTo(4);

        Long inboxRows = tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM wallet.processed_event WHERE event_id = CAST(:id AS uuid)")
                .setParameter("id", eventId.toString()).getSingleResult()).longValue());
        assertThat(inboxRows).isEqualTo(1);
        Long balanceRows = tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM wallet.wallet_balance WHERE player_id = CAST(:id AS uuid)")
                .setParameter("id", playerId).getSingleResult()).longValue());
        assertThat(balanceRows).isEqualTo(4);
    }

    @Test
    void everythingLivesInTheWalletSchemaNotPublic() {
        Object publicInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('public.processed_event') AS text)").getSingleResult());
        Object walletInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('wallet.processed_event') AS text)").getSingleResult());
        assertThat(publicInbox).isNull();
        assertThat(walletInbox).isNotNull();
    }

    @Test
    void unprocessableRecordsGoToTheDeadLetterTopic() throws Exception {
        String badJsonKey = "bad-" + UUID.randomUUID();
        String v2Key = "v2-" + UUID.randomUUID();
        String badIdKey = "bad-id-" + UUID.randomUUID();

        send(PLAYER_TOPIC, badJsonKey, "this is not json");
        send(PLAYER_TOPIC, v2Key, playerEvent(UUID.randomUUID(), "player.PlayerCreated", 2, UUID.randomUUID().toString()));
        send(PLAYER_TOPIC, badIdKey, playerCreated(UUID.randomUUID(), "not-a-uuid"));

        List<ConsumerRecord<String, String>> dead = readTopic(DLT, Duration.ofSeconds(10),
                r -> List.of(badJsonKey, v2Key, badIdKey).contains(r.key()));
        assertThat(dead).extracting(ConsumerRecord::key).containsExactlyInAnyOrder(badJsonKey, v2Key, badIdKey);

        String playerId = UUID.randomUUID().toString();
        send(PLAYER_TOPIC, playerId, playerCreated(UUID.randomUUID(), playerId));
        assertThat(awaitWallet(playerId).get("cash").asLong()).isEqualTo(5_000_000);
    }

    @Test
    void tokensWithAWrongKeyOrIssuerAreRejected() {
        String playerId = UUID.randomUUID().toString();

        assertThat(getMe(token(playerId, "some-other-secret-some-other-secret-1234", ISSUER)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(playerId, SECRET, "someone-else")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(playerId)).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
