package com.airlinemanager.homeview;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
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

/** {@code world.GameWorldStarted} → cached clock → {@code gameTime} in GET /api/home/me (ADR 0005). */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + HomeViewGameTimeIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms"
})
class HomeViewGameTimeIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String WORLD_TOPIC = "world.world.events.v1";
    static final String WORLD_DLT = "world.world.events.v1.home-view-service.dlt";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final Instant EPOCH = Instant.parse("2066-01-01T00:00:00Z");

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

    static String token(String subject) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer("airline-manager-auth")
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    static String envelope(UUID eventId, String eventType, String aggregateId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"GameWorld","aggregateId":"%s",
                 "occurredAt":"%s","producer":"test","futureField":"ignored","payload":%s}
                """.formatted(eventId, eventType, aggregateId, occurredAt, payload);
    }

    static String gameWorldStarted(UUID eventId, Instant startedAt, int speed) {
        return envelope(eventId, "world.GameWorldStarted", "main", startedAt,
                "{\"worldId\":\"main\",\"gameEpoch\":\"%s\",\"startedAt\":\"%s\",\"speed\":%d,\"futureField\":1}"
                        .formatted(EPOCH, startedAt, speed));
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

    JsonNode awaitDashboard(String playerId, Predicate<JsonNode> ready) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token(playerId));
            ResponseEntity<JsonNode> response = http.exchange("/api/home/me", HttpMethod.GET,
                    new HttpEntity<>(headers), JsonNode.class);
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
    void gameTimeIsComputedFromTheCachedWorldAndMalformedEventsGoToTheDlt() throws Exception {
        String playerId = UUID.randomUUID().toString();
        send(PLAYER_TOPIC, playerId, playerCreated(playerId));
        JsonNode before = awaitDashboard(playerId, body -> !body.get("player").isNull());
        assertThat(before.get("gameTime").isNull()).isTrue();

        Instant startedAt = Instant.now().minusSeconds(60);
        UUID eventId = UUID.randomUUID();
        send(WORLD_TOPIC, "main", "this is not json");
        send(WORLD_TOPIC, "main", envelope(UUID.randomUUID(), "world.GameWorldStarted", "main", startedAt,
                "{\"worldId\":\"main\",\"gameEpoch\":\"not-a-time\",\"startedAt\":\"%s\",\"speed\":60}".formatted(startedAt)));
        send(WORLD_TOPIC, "main", gameWorldStarted(eventId, startedAt, 60));
        send(WORLD_TOPIC, "main", gameWorldStarted(eventId, startedAt, 60));                                  // duplicate
        send(WORLD_TOPIC, "main", gameWorldStarted(UUID.randomUUID(), startedAt.minusSeconds(3_600), 1));     // stale

        JsonNode body = awaitDashboard(playerId, b -> !b.get("gameTime").isNull());
        assertThat(body.at("/gameTime/speed").asInt()).isEqualTo(60);
        Instant now = Instant.parse(body.at("/gameTime/now").asText());
        // 60 real seconds (plus test time) at speed 60: a bit over one game hour after the epoch.
        assertThat(now).isBetween(EPOCH.plus(Duration.ofMinutes(60)), EPOCH.plus(Duration.ofMinutes(120)));

        assertThat(readTopic(WORLD_DLT, Duration.ofSeconds(8), "main"::equals)).hasSize(2);
        // The stale event arrived last but did not replace speed 60.
        assertThat(awaitDashboard(playerId, b -> true).at("/gameTime/speed").asInt()).isEqualTo(60);
    }
}
