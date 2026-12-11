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
 * {@code network.route.events.v1} → {@code home_route} → {@code routes} in GET /api/home/me (ADR 0009).
 * Envelopes are shaped exactly like the frozen v1 contract (key = playerId). Every scenario ends with
 * a "sentinel" route on the same key: once it is visible, everything sent before it on that partition
 * has been consumed, so absent routes are really absent and not just late.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + HomeViewRoutesIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms"
})
class HomeViewRoutesIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ROUTE_TOPIC = "network.route.events.v1";
    static final String ROUTE_DLT = "network.route.events.v1.home-view-service.dlt";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");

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

    /** The published-language envelope (ARCHITECTURE.md section 7) of a route event. */
    static String envelope(UUID eventId, String eventType, String routeId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Route","aggregateId":"%s",
                 "occurredAt":"%s","producer":"network-service","payload":%s}
                """.formatted(eventId, eventType, routeId, occurredAt, payload);
    }

    /** {@code network.RouteOpened} v1: routeId, playerId, from, to, fromLat, fromLon, toLat, toLon, distanceKm. */
    static String routeOpened(UUID eventId, String routeId, String playerId, String from, String to, Instant at) {
        return envelope(eventId, "network.RouteOpened", routeId, at, """
                {"routeId":"%s","playerId":"%s","from":"%s","to":"%s","fromLat":25.2532,"fromLon":55.3657,
                 "toLat":51.47,"toLon":-0.4543,"distanceKm":5479}""".formatted(routeId, playerId, from, to));
    }

    /** {@code network.RouteClosed} v1: routeId, playerId. */
    static String routeClosed(String routeId, String playerId, Instant at) {
        return envelope(UUID.randomUUID(), "network.RouteClosed", routeId, at,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\"}".formatted(routeId, playerId));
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

    static List<String> routeIds(JsonNode body) {
        return StreamSupport.stream(body.get("routes").spliterator(), false).map(r -> r.get("id").asText()).toList();
    }

    static Predicate<JsonNode> showsRoute(String routeId) {
        return body -> routeIds(body).contains(routeId);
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
    void openedRoutesAreShownAndClosedOnesRemoved() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        JsonNode empty = awaitDashboard(player, b -> !b.get("player").isNull());
        assertThat(empty.get("routes").isArray()).isTrue();
        assertThat(empty.get("routes")).isEmpty();

        String dxbLhr = newId();
        String dxbSin = newId();
        UUID openEventId = UUID.randomUUID();
        send(ROUTE_TOPIC, player, envelope(UUID.randomUUID(), "network.RouteOpeningRequested", dxbLhr, T0,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\",\"from\":\"DXB\",\"to\":\"LHR\"}".formatted(dxbLhr, player)));
        send(ROUTE_TOPIC, player, routeOpened(openEventId, dxbLhr, player, "DXB", "LHR", T0.plusSeconds(1)));
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), dxbSin, player, "DXB", "SIN", T0.plusSeconds(2)));

        JsonNode both = awaitDashboard(player, b -> routeIds(b).size() == 2);
        assertThat(routeIds(both)).containsExactly(dxbLhr, dxbSin);
        JsonNode first = both.get("routes").get(0);
        assertThat(first.get("from").asText()).isEqualTo("DXB");
        assertThat(first.get("to").asText()).isEqualTo("LHR");
        assertThat(first.get("fromLat").asDouble()).isEqualTo(25.2532);
        assertThat(first.get("fromLon").asDouble()).isEqualTo(55.3657);
        assertThat(first.get("toLat").asDouble()).isEqualTo(51.47);
        assertThat(first.get("toLon").asDouble()).isEqualTo(-0.4543);
        assertThat(first.has("distanceKm")).isFalse();

        String sentinel = newId();
        send(ROUTE_TOPIC, player, routeClosed(dxbLhr, player, T0.plusSeconds(10)));
        send(ROUTE_TOPIC, player, routeOpened(openEventId, dxbLhr, player, "DXB", "LHR", T0.plusSeconds(1))); // duplicate
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), dxbLhr, player, "DXB", "LHR", T0.plusSeconds(1))); // replay
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), sentinel, player, "LHR", "JFK", T0.plusSeconds(20)));

        JsonNode after = awaitDashboard(player, showsRoute(sentinel));
        assertThat(routeIds(after)).containsExactly(dxbSin, sentinel);
    }

    @Test
    void aCloseThatArrivesBeforeItsOpenDoesNotLeaveTheRouteBehind() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        String route = newId();
        String sentinel = newId();

        send(ROUTE_TOPIC, player, routeClosed(route, player, T0.plusSeconds(10)));
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), route, player, "DXB", "LHR", T0));
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), sentinel, player, "SIN", "SYD", T0.plusSeconds(20)));

        JsonNode body = awaitDashboard(player, showsRoute(sentinel));
        assertThat(routeIds(body)).containsExactly(sentinel);
    }

    @Test
    void routesProjectedBeforeTheDashboardWaitForItAndArePrivate() throws Exception {
        String player = newId();
        String other = newId();
        String route = newId();
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), route, player, "DXB", "LHR", T0));
        send(PLAYER_TOPIC, other, playerCreated(other));
        awaitDashboard(other, b -> !b.get("player").isNull());

        // Not ready until the player's dashboard row exists, although the route may already be projected.
        ResponseEntity<JsonNode> notReady = getHome(player);
        assertThat(notReady.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notReady.getBody().get("code").asText()).isEqualTo("home.not_ready");

        send(PLAYER_TOPIC, player, playerCreated(player));
        JsonNode body = awaitDashboard(player, showsRoute(route));
        assertThat(routeIds(body)).containsExactly(route);
        assertThat(awaitDashboard(other, b -> true).get("routes")).isEmpty();
    }

    @Test
    void malformedRouteEventsGoToTheDlt() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        String sentinel = newId();

        send(ROUTE_TOPIC, player, "this is not json");
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), newId(), player, "dxb", "LHR", T0));         // bad IATA
        send(ROUTE_TOPIC, player, envelope(UUID.randomUUID(), "network.RouteOpened", newId(), T0,
                "{\"routeId\":\"%s\",\"playerId\":\"%s\",\"from\":\"DXB\",\"to\":\"LHR\"}".formatted(newId(), player))); // no coordinates
        send(ROUTE_TOPIC, player, routeOpened(UUID.randomUUID(), sentinel, player, "DXB", "LHR", T0));

        JsonNode body = awaitDashboard(player, showsRoute(sentinel));
        assertThat(routeIds(body)).containsExactly(sentinel);
        assertThat(readTopic(ROUTE_DLT, Duration.ofSeconds(8), player::equals)).hasSize(3);
    }
}
