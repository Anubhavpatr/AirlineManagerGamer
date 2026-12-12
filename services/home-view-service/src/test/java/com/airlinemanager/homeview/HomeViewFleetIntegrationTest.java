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

/**
 * {@code fleet.aircraft.events.v1} → {@code home_fleet} → {@code fleet} in GET /api/home/me (ADR 0012).
 * Envelopes are shaped exactly like the frozen v1 contract (key = playerId). Every scenario ends with
 * a "sentinel" delivery on the same key: once the aircraft count shows it, everything sent before it
 * on that partition has been consumed.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + HomeViewFleetIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms"
})
class HomeViewFleetIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String FLEET_TOPIC = "fleet.aircraft.events.v1";
    static final String FLEET_DLT = "fleet.aircraft.events.v1.home-view-service.dlt";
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

    /** The published-language envelope (ARCHITECTURE.md section 7) of an aircraft event. */
    static String envelope(UUID eventId, String eventType, String aircraftId, Instant occurredAt, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Aircraft","aggregateId":"%s",
                 "occurredAt":"%s","producer":"fleet-service","payload":%s}
                """.formatted(eventId, eventType, aircraftId, occurredAt, payload);
    }

    /** {@code fleet.AircraftDelivered} v1: aircraftId, playerId, modelId, modelName, registration, economy, business, first. */
    static String delivered(UUID eventId, String aircraftId, String playerId, Instant at) {
        return envelope(eventId, "fleet.AircraftDelivered", aircraftId, at, """
                {"aircraftId":"%s","playerId":"%s","modelId":"a320neo","modelName":"Airbus A320neo",
                 "registration":"A6-AMA","economy":150,"business":12,"first":0}""".formatted(aircraftId, playerId));
    }

    /** {@code fleet.AircraftAssigned} v1: aircraftId, playerId, routeId, weeklyRotations. */
    static String assigned(UUID eventId, String aircraftId, String playerId, String routeId, Instant at) {
        return envelope(eventId, "fleet.AircraftAssigned", aircraftId, at, """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":7}"""
                .formatted(aircraftId, playerId, routeId));
    }

    /** {@code fleet.AircraftUnassigned} v1: aircraftId, playerId, routeId, reason. */
    static String unassigned(String aircraftId, String playerId, String routeId, Instant at) {
        return envelope(UUID.randomUUID(), "fleet.AircraftUnassigned", aircraftId, at, """
                {"aircraftId":"%s","playerId":"%s","routeId":"%s","reason":"REASSIGNED"}"""
                .formatted(aircraftId, playerId, routeId));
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

    static Predicate<JsonNode> aircraft(int count) {
        return body -> body.hasNonNull("fleet") && body.get("fleet").get("aircraft").asInt() == count;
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
    void countersFollowDeliveriesAssignmentsAndDuplicates() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        JsonNode before = awaitDashboard(player, b -> !b.get("player").isNull());
        assertThat(before.has("fleet")).isTrue();
        assertThat(before.get("fleet").isNull()).isTrue();

        String a1 = newId();
        String a2 = newId();
        String route1 = newId();
        String route2 = newId();
        UUID deliveredA1 = UUID.randomUUID();
        UUID assignedA1 = UUID.randomUUID();
        send(FLEET_TOPIC, player, envelope(UUID.randomUUID(), "fleet.AircraftOrdered", a1, T0,
                "{\"aircraftId\":\"%s\",\"playerId\":\"%s\"}".formatted(a1, player)));          // ignored
        send(FLEET_TOPIC, player, delivered(deliveredA1, a1, player, T0.plusSeconds(1)));
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a2, player, T0.plusSeconds(2)));
        send(FLEET_TOPIC, player, assigned(assignedA1, a1, player, route1, T0.plusSeconds(3)));
        // reassign a1: Unassigned(old route) then Assigned(new route)
        send(FLEET_TOPIC, player, unassigned(a1, player, route1, T0.plusSeconds(4)));
        send(FLEET_TOPIC, player, assigned(UUID.randomUUID(), a1, player, route2, T0.plusSeconds(4)));
        // redeliveries of already processed events
        send(FLEET_TOPIC, player, delivered(deliveredA1, a1, player, T0.plusSeconds(1)));
        send(FLEET_TOPIC, player, assigned(assignedA1, a1, player, route1, T0.plusSeconds(3)));
        send(FLEET_TOPIC, player, envelope(UUID.randomUUID(), "fleet.MaintenanceCheckCompleted", a2,
                T0.plusSeconds(5), "{\"aircraftId\":\"%s\",\"playerId\":\"%s\"}".formatted(a2, player))); // ignored
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), newId(), player, T0.plusSeconds(6)));   // sentinel

        JsonNode body = awaitDashboard(player, aircraft(3));
        assertThat(body.get("fleet").get("aircraft").asInt()).isEqualTo(3);
        assertThat(body.get("fleet").get("unassigned").asInt()).isEqualTo(2); // a2 and the sentinel
        assertThat(body.get("fleet").size()).isEqualTo(3); // aircraft, unassigned, onOrder (ADR 0020)
        assertThat(body.get("fleet").get("onOrder").asInt()).isZero(); // 6a-style deliveries: floor at 0
        assertThat(body.get("player").get("displayName").asText()).isEqualTo("pilot1");
        assertThat(body.get("routes").isArray()).isTrue();
    }

    /** {@code fleet.AircraftDeliveryScheduled} v1: aircraftId, playerId, modelId, registration, deliveryDueAt. */
    static String deliveryScheduled(UUID eventId, String aircraftId, String playerId, Instant at) {
        return envelope(eventId, "fleet.AircraftDeliveryScheduled", aircraftId, at, """
                {"aircraftId":"%s","playerId":"%s","modelId":"KS-40","registration":"AM-7Q2K","deliveryDueAt":"%s"}"""
                .formatted(aircraftId, playerId, at.plusSeconds(600)));
    }

    /** {@code fleet.AircraftSold} v1: aircraftId, playerId, modelId, registration, value, requestId. */
    static String sold(UUID eventId, String aircraftId, String playerId, Instant at) {
        return envelope(eventId, "fleet.AircraftSold", aircraftId, at, """
                {"aircraftId":"%s","playerId":"%s","modelId":"KS-40","registration":"AM-7Q2K","value":960000,
                 "requestId":"%s"}""".formatted(aircraftId, playerId, UUID.randomUUID()));
    }

    /** Round 6 (ADR 0020): on order, delivered and sold through Kafka, once per event id. */
    @Test
    void onOrderAndSoldCountsFollowTheFleetEvents() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        String a1 = newId();
        String a2 = newId();
        String a3 = newId();
        UUID scheduledA1 = UUID.randomUUID();
        UUID soldA1 = UUID.randomUUID();

        send(FLEET_TOPIC, player, deliveryScheduled(scheduledA1, a1, player, T0));
        send(FLEET_TOPIC, player, deliveryScheduled(UUID.randomUUID(), a2, player, T0.plusSeconds(1)));
        send(FLEET_TOPIC, player, deliveryScheduled(UUID.randomUUID(), a3, player, T0.plusSeconds(2)));
        send(FLEET_TOPIC, player, deliveryScheduled(scheduledA1, a1, player, T0)); // redelivery
        JsonNode ordered = awaitDashboard(player, b -> b.hasNonNull("fleet")
                && b.get("fleet").get("onOrder").asInt() == 3);
        assertThat(ordered.get("fleet").get("aircraft").asInt()).isZero();
        assertThat(ordered.get("fleet").get("unassigned").asInt()).isZero();

        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a1, player, T0.plusSeconds(600)));
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a2, player, T0.plusSeconds(601)));
        send(FLEET_TOPIC, player, assigned(UUID.randomUUID(), a2, player, newId(), T0.plusSeconds(602)));
        send(FLEET_TOPIC, player, sold(soldA1, a1, player, T0.plusSeconds(700)));
        send(FLEET_TOPIC, player, sold(soldA1, a1, player, T0.plusSeconds(700))); // redelivery
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a3, player, T0.plusSeconds(800))); // sentinel

        JsonNode body = awaitDashboard(player, b -> b.hasNonNull("fleet")
                && b.get("fleet").get("onOrder").asInt() == 0 && b.get("fleet").get("aircraft").asInt() == 2);
        assertThat(body.get("fleet").get("aircraft").asInt()).isEqualTo(2);    // a2, a3 (a1 sold)
        assertThat(body.get("fleet").get("unassigned").asInt()).isEqualTo(1);  // a3
        assertThat(body.get("fleet").get("onOrder").asInt()).isZero();
    }

    @Test
    void anAssignWithoutADeliveryIsClampedAtZero() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        String a1 = newId();

        send(FLEET_TOPIC, player, assigned(UUID.randomUUID(), a1, player, newId(), T0));
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a1, player, T0.plusSeconds(1))); // sentinel

        JsonNode body = awaitDashboard(player, aircraft(1));
        assertThat(body.get("fleet").get("unassigned").asInt()).isEqualTo(1);
    }

    @Test
    void fleetProjectedBeforeTheDashboardWaitsForIt() throws Exception {
        String player = newId();
        String other = newId();
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), newId(), player, T0));
        send(PLAYER_TOPIC, other, playerCreated(other));
        awaitDashboard(other, b -> !b.get("player").isNull());

        ResponseEntity<JsonNode> notReady = getHome(player);
        assertThat(notReady.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notReady.getBody().get("code").asText()).isEqualTo("home.not_ready");

        send(PLAYER_TOPIC, player, playerCreated(player));
        JsonNode body = awaitDashboard(player, aircraft(1));
        assertThat(body.get("fleet").get("unassigned").asInt()).isEqualTo(1);
        assertThat(awaitDashboard(other, b -> true).get("fleet").isNull()).isTrue();
    }

    @Test
    void malformedAircraftEventsGoToTheDlt() throws Exception {
        String player = newId();
        send(PLAYER_TOPIC, player, playerCreated(player));
        String a1 = newId();

        send(FLEET_TOPIC, player, "this is not json");
        send(FLEET_TOPIC, player, envelope(UUID.randomUUID(), "fleet.AircraftDelivered", a1, T0,
                "{\"aircraftId\":\"%s\"}".formatted(a1)));                                         // no playerId
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a1, player, T0).replace("\"eventVersion\":1",
                "\"eventVersion\":2"));                                                             // unknown version
        send(FLEET_TOPIC, player, delivered(UUID.randomUUID(), a1, player, T0.plusSeconds(1)));     // sentinel

        JsonNode body = awaitDashboard(player, aircraft(1));
        assertThat(body.get("fleet").get("unassigned").asInt()).isEqualTo(1);
        assertThat(readTopic(FLEET_DLT, Duration.ofSeconds(8), player::equals)).hasSize(3);
    }
}
