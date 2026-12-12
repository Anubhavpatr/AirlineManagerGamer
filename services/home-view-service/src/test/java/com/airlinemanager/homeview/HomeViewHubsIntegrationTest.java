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
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code network.hub.events.v1} → {@code home_hub} → {@code hubs} in GET /api/home/me (ADR 0014).
 * Envelopes are shaped exactly like the frozen v1 contract (key = playerId). Every scenario ends with
 * a "sentinel" hub on the same key: once it is visible, everything sent before it on that partition
 * has been consumed, so absent hubs are really absent and not just late.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + HomeViewHubsIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms"
})
class HomeViewHubsIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String HUB_TOPIC = "network.hub.events.v1";
    static final String HUB_DLT = "network.hub.events.v1.home-view-service.dlt";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final Instant T0 = Instant.parse("2026-12-12T04:14:51Z");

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

    /** The published-language envelope (ARCHITECTURE.md section 7) of a hub event. */
    static String envelope(UUID eventId, String eventType, String hubId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Hub","aggregateId":"%s",
                 "occurredAt":"%s","producer":"network-service","payload":%s}
                """.formatted(eventId, eventType, hubId, occurredAt, payload);
    }

    /** {@code network.HubOpened} v1: hubId, playerId, iata, latitude, longitude, runwayCategory, free, price. */
    static String hubOpened(UUID eventId, String hubId, String playerId, String iata, Instant at) {
        return envelope(eventId, "network.HubOpened", hubId, at, """
                {"hubId":"%s","playerId":"%s","iata":"%s","latitude":25.2528,"longitude":55.3644,
                 "runwayCategory":10,"free":true,"price":0}""".formatted(hubId, playerId, iata));
    }

    /** {@code network.HubPurchaseCancelled} v1: hubId, playerId, iata, reason. */
    static String hubPurchaseCancelled(String hubId, String playerId, String iata, Instant at) {
        return envelope(UUID.randomUUID(), "network.HubPurchaseCancelled", hubId, at, """
                {"hubId":"%s","playerId":"%s","iata":"%s","reason":"wallet.insufficient_funds"}"""
                .formatted(hubId, playerId, iata));
    }

    static String playerCreated(String id) {
        return """
                {"eventId":"%s","eventType":"player.PlayerCreated","eventVersion":1,"aggregateType":"Player",
                 "aggregateId":"%s","occurredAt":"%s","producer":"test",
                 "payload":{"playerId":"%s","displayName":"pilot1","avatarUrl":null,"rank":1}}
                """.formatted(UUID.randomUUID(), id, Instant.now(), id);
    }

    static String newId() {
        return UUID.randomUUID().toString();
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

    static List<String> hubIds(JsonNode body) {
        return StreamSupport.stream(body.get("hubs").spliterator(), false).map(h -> h.get("hubId").asText()).toList();
    }

    static Predicate<JsonNode> showsHub(String hubId) {
        return body -> hubIds(body).contains(hubId);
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
    void hubsAreEmptyUntilTheFirstHubOpenedThenListedInOrder() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        JsonNode empty = awaitDashboard(player, b -> !b.get("player").isNull());
        assertThat(empty.get("hubs").isArray()).isTrue();
        assertThat(empty.get("hubs")).isEmpty();

        String first = newId();
        String second = newId();
        UUID openEventId = UUID.randomUUID();
        send(HUB_TOPIC, player, hubOpened(openEventId, first, player, "DXB", T0));
        send(HUB_TOPIC, player, hubOpened(UUID.randomUUID(), second, player, "LHR", T0.plusSeconds(60)));

        JsonNode both = awaitDashboard(player, b -> hubIds(b).size() == 2);
        assertThat(hubIds(both)).containsExactly(first, second);
        JsonNode dxb = both.get("hubs").get(0);
        assertThat(dxb.get("iata").asText()).isEqualTo("DXB");
        assertThat(dxb.get("latitude").asDouble()).isEqualTo(25.2528);
        assertThat(dxb.get("longitude").asDouble()).isEqualTo(55.3644);
        assertThat(dxb.size()).isEqualTo(4); // hubId, iata, latitude, longitude only
        assertThat(both.get("airline").isNull()).isTrue();

        // A duplicate, a cancelled purchase and a stale replay change nothing.
        String cancelled = newId();
        String sentinel = newId();
        send(HUB_TOPIC, player, hubOpened(openEventId, first, player, "DXB", T0));                    // duplicate
        send(HUB_TOPIC, player, hubPurchaseCancelled(cancelled, player, "SIN", T0.plusSeconds(70)));
        send(HUB_TOPIC, player, hubOpened(UUID.randomUUID(), first, player, "DXB", T0.minusSeconds(5))); // stale
        send(HUB_TOPIC, player, hubOpened(UUID.randomUUID(), sentinel, player, "SYD", T0.plusSeconds(120)));

        JsonNode after = awaitDashboard(player, showsHub(sentinel));
        assertThat(hubIds(after)).containsExactly(first, second, sentinel);
    }

    @Test
    void hubsProjectedBeforeTheDashboardWaitForItAndArePrivate() throws Exception {
        String player = newId();
        String other = newId();
        String hub = newId();
        send(HUB_TOPIC, player, hubOpened(UUID.randomUUID(), hub, player, "DXB", T0));
        send(PLAYER_TOPIC, other, playerCreated(other));
        awaitDashboard(other, b -> !b.get("player").isNull());

        // Not ready until the player's dashboard row exists, although the hub may already be projected.
        ResponseEntity<JsonNode> notReady = getHome(player);
        assertThat(notReady.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notReady.getBody().get("code").asText()).isEqualTo("home.not_ready");

        send(PLAYER_TOPIC, player, playerCreated(player));
        JsonNode body = awaitDashboard(player, showsHub(hub));
        assertThat(hubIds(body)).containsExactly(hub);
        assertThat(awaitDashboard(other, b -> true).get("hubs")).isEmpty();
    }

    @Test
    void malformedHubEventsGoToTheDlt() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        String sentinel = newId();

        send(HUB_TOPIC, player, "this is not json");
        send(HUB_TOPIC, player, hubOpened(UUID.randomUUID(), newId(), player, "dxb", T0));              // bad IATA
        send(HUB_TOPIC, player, envelope(UUID.randomUUID(), "network.HubOpened", newId(), T0,
                "{\"hubId\":\"%s\",\"playerId\":\"%s\",\"iata\":\"DXB\"}".formatted(newId(), player))); // no coordinates
        send(HUB_TOPIC, player, hubOpened(UUID.randomUUID(), sentinel, player, "DXB", T0));

        JsonNode body = awaitDashboard(player, showsHub(sentinel));
        assertThat(hubIds(body)).containsExactly(sentinel);
        assertThat(readTopic(HUB_DLT, Duration.ofSeconds(8), player::equals)).hasSize(3);
    }
}
