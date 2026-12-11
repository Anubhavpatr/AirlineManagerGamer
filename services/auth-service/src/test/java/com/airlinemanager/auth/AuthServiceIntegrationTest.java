package com.airlinemanager.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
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
        "spring.flyway.locations=classpath:db/migration,classpath:db/legacy-fixture",
        "outbox.relay.poll-interval=100ms"
})
class AuthServiceIntegrationTest {

    static final String TOPIC = "identity.user.events.v1";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired TestRestTemplate http;
    final ObjectMapper mapper = new ObjectMapper();

    private ResponseEntity<JsonNode> register(String username, String email) {
        return http.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", "correct-horse"), JsonNode.class);
    }

    @Test
    void registerPublishesUserRegisteredThroughTheOutbox() throws Exception {
        ResponseEntity<JsonNode> response = register("pilot1", "pilot1@example.com");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String userId = response.getBody().get("userId").asText();
        assertThat(UUID.fromString(userId).version()).isEqualTo(7);

        JsonNode claims = mapper.readTree(Base64.getUrlDecoder().decode(
                response.getBody().get("token").asText().split("\\.")[1]));
        assertThat(claims.get("sub").asText()).isEqualTo(userId);
        assertThat(claims.get("preferred_username").asText()).isEqualTo("pilot1");

        ConsumerRecord<String, String> record = awaitEvent(e -> e.at("/payload/username").asText().equals("pilot1"));
        JsonNode envelope = mapper.readTree(record.value());
        assertThat(record.key()).isEqualTo(userId);
        assertThat(envelope.get("eventType").asText()).isEqualTo("identity.UserRegistered");
        assertThat(envelope.get("eventVersion").asInt()).isEqualTo(1);
        assertThat(envelope.get("producer").asText()).isEqualTo("auth-service");
        assertThat(envelope.get("aggregateId").asText()).isEqualTo(userId);
        assertThat(envelope.at("/payload/userId").asText()).isEqualTo(userId);
        assertThat(envelope.at("/payload/email").asText()).isEqualTo("pilot1@example.com");
        assertThat(envelope.get("payload").size()).isEqualTo(3); // nothing else, no password data
        assertThat(new String(record.headers().lastHeader("eventId").value(), StandardCharsets.UTF_8))
                .isEqualTo(envelope.get("eventId").asText());

        ResponseEntity<JsonNode> login = http.postForEntity("/api/auth/login",
                Map.of("username", "pilot1", "password", "correct-horse"), JsonNode.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().get("userId").asText()).isEqualTo(userId);
    }

    @Test
    void legacyAccountIsMigratedToUuidAndAnnouncedByTheBackfill() throws Exception {
        ConsumerRecord<String, String> record = awaitEvent(e -> e.at("/payload/username").asText().equals("legacy-pilot"));

        JsonNode envelope = mapper.readTree(record.value());
        UUID.fromString(envelope.at("/payload/userId").asText()); // throws if not a UUID
        assertThat(record.key()).isEqualTo(envelope.at("/payload/userId").asText());
        assertThat(envelope.get("occurredAt").asText()).isEqualTo("2026-01-01T00:00:00Z");

        ResponseEntity<JsonNode> duplicate = register("legacy-pilot", "someone-else@example.com");
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asText()).isEqualTo("identity.username_taken");
    }

    @Test
    void concurrentRegistrationsOfOneUsernameProduceOneAccountAndCleanConflicts() {
        List<CompletableFuture<HttpStatusCode>> calls = IntStream.range(0, 8)
                .mapToObj(i -> CompletableFuture.supplyAsync(() ->
                        register("racer", "racer" + i + "@example.com").getStatusCode()))
                .toList();

        List<HttpStatusCode> statuses = calls.stream().map(CompletableFuture::join).toList();

        assertThat(statuses).filteredOn(s -> s.equals(HttpStatus.CREATED)).hasSize(1);
        assertThat(statuses).filteredOn(s -> s.equals(HttpStatus.CONFLICT)).hasSize(7);
    }

    private ConsumerRecord<String, String> awaitEvent(Predicate<JsonNode> match) throws Exception {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(TOPIC));
            List<String> seen = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 30_000;
            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    seen.add(record.value());
                    if (match.test(mapper.readTree(record.value()))) {
                        return record;
                    }
                }
            }
            throw new AssertionError("No matching event on " + TOPIC + " within 30 s; saw " + seen);
        }
    }
}
