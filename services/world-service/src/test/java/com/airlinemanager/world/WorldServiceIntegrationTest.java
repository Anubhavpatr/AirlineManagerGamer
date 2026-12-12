package com.airlinemanager.world;

import com.airlinemanager.world.application.port.in.StartGameWorldCommand;
import com.airlinemanager.world.application.port.in.StartGameWorldUseCase;
import com.airlinemanager.world.domain.model.GameSpeed;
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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Clock settings come from the real application.yml (epoch 2066-01-01, speed 60). */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + WorldServiceIntegrationTest.SECRET,
        "outbox.relay.poll-interval=100ms"
})
class WorldServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String WORLD_TOPIC = "world.world.events.v1";
    static final Instant EPOCH = Instant.parse("2066-01-01T00:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=world");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired StartGameWorldUseCase startGameWorld;
    final ObjectMapper mapper = new ObjectMapper();

    // --- helpers -------------------------------------------------------------------------------

    static String token(String secret) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(UUID.randomUUID().toString()).issuer(ISSUER)
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    ResponseEntity<JsonNode> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    ResponseEntity<JsonNode> get(String path) {
        return get(path, token(SECRET));
    }

    long count(String sql) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }

    List<ConsumerRecord<String, String>> readTopic(String topic, Duration wait) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(topic));
            List<ConsumerRecord<String, String>> records = new ArrayList<>();
            long deadline = System.currentTimeMillis() + wait.toMillis();
            while (System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(300)).forEach(records::add);
            }
            return records;
        }
    }

    // --- tests ---------------------------------------------------------------------------------

    @Test
    void startUpStartsTheClockOnceAndPublishesGameWorldStarted() throws Exception {
        // A second start (another replica, a restart with other settings) changes nothing.
        assertThat(startGameWorld.startIfAbsent(new StartGameWorldCommand(Instant.parse("2100-01-01T00:00:00Z"),
                new GameSpeed(1)))).isEqualTo(StartGameWorldUseCase.Outcome.ALREADY_STARTED);

        ResponseEntity<JsonNode> clock = get("/api/world/clock");
        assertThat(clock.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(clock.getBody().get("speed").asInt()).isEqualTo(60);
        Instant now = Instant.parse(clock.getBody().get("now").asText());
        assertThat(now).isBetween(EPOCH, EPOCH.plus(Duration.ofDays(1)));

        assertThat(count("SELECT count(*) FROM world.game_world")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM world.outbox_event")).isEqualTo(1);

        List<ConsumerRecord<String, String>> events = readTopic(WORLD_TOPIC, Duration.ofSeconds(6));
        assertThat(events).hasSize(1);
        assertThat(events.get(0).key()).isEqualTo("main");
        JsonNode envelope = mapper.readTree(events.get(0).value());
        assertThat(envelope.get("eventType").asText()).isEqualTo("world.GameWorldStarted");
        assertThat(envelope.get("eventVersion").asInt()).isEqualTo(1);
        assertThat(envelope.get("aggregateType").asText()).isEqualTo("GameWorld");
        assertThat(envelope.get("producer").asText()).isEqualTo("world-service");
        assertThat(envelope.at("/payload/worldId").asText()).isEqualTo("main");
        assertThat(envelope.at("/payload/gameEpoch").asText()).isEqualTo("2066-01-01T00:00:00Z");
        assertThat(envelope.at("/payload/speed").asInt()).isEqualTo(60);
        assertThat(Instant.parse(envelope.at("/payload/startedAt").asText())).isBefore(Instant.now());
    }

    @Test
    void airportsAreSeededAndSearchable() {
        ResponseEntity<JsonNode> all = get("/api/world/airports");
        assertThat(all.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(all.getBody().size()).isEqualTo(250);
        assertThat(all.getBody().get(0).get("iata").asText()).isEqualTo("ABJ"); // ordered by IATA

        JsonNode london = get("/api/world/airports?q=LONDON").getBody();
        assertThat(london.findValuesAsText("iata")).containsExactly("LGW", "LHR", "STN");

        assertThat(get("/api/world/airports?q=dxb").getBody().findValuesAsText("iata")).containsExactly("DXB");
        assertThat(get("/api/world/airports?q=São").getBody().findValuesAsText("iata")).containsExactly("CGH", "GRU");
        assertThat(get("/api/world/airports?q=%25").getBody().size()).isZero(); // "%" is literal

        JsonNode dxb = get("/api/world/airports/dxb").getBody();
        assertThat(dxb.get("name").asText()).isEqualTo("Dubai International Airport");
        assertThat(dxb.get("countryCode").asText()).isEqualTo("AE");
        assertThat(dxb.get("runwayMeters").asInt()).isPositive();
        assertThat(dxb.get("runwayCategory").asInt()).isBetween(1, 10);
        // ADR 0014, additive fields, default rules from application.yml.
        assertThat(dxb.get("countryName").asText()).isEqualTo("United Arab Emirates");
        assertThat(dxb.get("continent").asText()).isEqualTo("AS");
        long passengers = dxb.get("annualPassengers").asLong();
        assertThat(passengers).isGreaterThanOrEqualTo(60_000_000);
        assertThat(dxb.get("trafficStars").asInt()).isEqualTo(5);
        assertThat(dxb.get("taxPerFlight").asLong()).isEqualTo(500 + passengers / 20_000);
        // ADR 0023: market size 1..10 from yearly passengers (default thresholds; DXB is above 57 M).
        assertThat(dxb.get("marketSize").asInt()).isEqualTo(10);

        for (JsonNode airport : all.getBody()) {
            assertThat(airport.get("countryName").asText()).isNotBlank();
            assertThat(airport.get("continent").asText()).isIn("AF", "AS", "EU", "NA", "SA", "OC");
            assertThat(airport.get("annualPassengers").asLong()).isNotNegative();
            assertThat(airport.get("trafficStars").asInt()).isBetween(1, 5);
            assertThat(airport.get("taxPerFlight").asLong()).isGreaterThanOrEqualTo(500);
            assertThat(airport.get("marketSize").asInt()).as("market size of %s", airport.get("iata"))
                    .isEqualTo(com.airlinemanager.world.domain.model.MarketSizeRule.DEFAULT.sizeFor(
                            new com.airlinemanager.world.domain.model.AnnualPassengers(
                                    airport.get("annualPassengers").asLong())).value());
        }

        ResponseEntity<JsonNode> missing = get("/api/world/airports/XXX");
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getBody().get("code").asText()).isEqualTo("world.airport_not_found");
    }

    @Test
    void theAirportBrowserCoversTheWholeWorld() {
        ResponseEntity<JsonNode> continents = get("/api/world/continents");
        assertThat(continents.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(continents.getBody().findValuesAsText("code")).containsExactly("AF", "AS", "EU", "NA", "SA", "OC");
        assertThat(continents.getBody().findValuesAsText("name")).containsExactly(
                "Africa", "Asia", "Europe", "North America", "South America", "Oceania");

        int totalCountries = 0;
        int totalAirports = 0;
        for (JsonNode continent : continents.getBody()) {
            String code = continent.get("code").asText();
            assertThat(continent.get("countries").asInt()).as(code).isPositive();
            assertThat(continent.get("airports").asInt()).as(code).isPositive();

            JsonNode countries = get("/api/world/continents/" + code.toLowerCase() + "/countries").getBody();
            assertThat(countries.size()).as(code).isEqualTo(continent.get("countries").asInt());
            List<String> names = countries.findValuesAsText("name");
            assertThat(names).as(code).isSortedAccordingTo(String::compareTo);

            int airportsInContinent = 0;
            for (JsonNode country : countries) {
                assertThat(country.get("continent").asText()).isEqualTo(code);
                int count = country.get("airports").asInt();
                assertThat(count).as(country.get("code").asText()).isPositive(); // every country has an airport

                JsonNode airports = get("/api/world/countries/" + country.get("code").asText() + "/airports").getBody();
                assertThat(airports.size()).isEqualTo(count);
                List<Long> passengers = new ArrayList<>();
                airports.forEach(a -> {
                    assertThat(a.get("countryCode").asText()).isEqualTo(country.get("code").asText());
                    assertThat(a.get("countryName").asText()).isEqualTo(country.get("name").asText());
                    assertThat(a.get("continent").asText()).isEqualTo(code);
                    passengers.add(a.get("annualPassengers").asLong());
                });
                assertThat(passengers).isSortedAccordingTo(Comparator.reverseOrder());
                airportsInContinent += count;
            }
            assertThat(airportsInContinent).as(code).isEqualTo(continent.get("airports").asInt());
            totalCountries += countries.size();
            totalAirports += airportsInContinent;
        }
        assertThat(totalCountries).isGreaterThanOrEqualTo(60);
        assertThat(totalAirports).isEqualTo(get("/api/world/airports").getBody().size());

        assertThat(get("/api/world/countries/GB/airports").getBody().get(0).get("iata").asText()).isEqualTo("LHR");

        ResponseEntity<JsonNode> noContinent = get("/api/world/continents/XX/countries");
        assertThat(noContinent.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noContinent.getBody().get("code").asText()).isEqualTo("world.continent_not_found");
        ResponseEntity<JsonNode> noCountry = get("/api/world/countries/ZZ/airports");
        assertThat(noCountry.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noCountry.getBody().get("code").asText()).isEqualTo("world.country_not_found");
    }

    @Test
    void everythingLivesInTheWorldSchemaAndNeedsAValidToken() {
        assertThat(count("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' "
                + "AND table_name IN ('airport', 'country', 'game_world', 'outbox_event', 'processed_event')")).isZero();
        assertThat(get("/api/world/clock", token("some-other-secret-some-other-secret-1234")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
