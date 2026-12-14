package com.airlinemanager.fleet.contract.pact;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.fleet.application.port.out.RunwayCategories;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.fleet.domain.model.Iata;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Consumer HTTP pact fleet-service → world-service (round 9 brief P-d.1): the real {@code WorldRunwayCategories} (its
 * {@code RestClient}) against the Pact mock server. {@code GET /api/world/airports/{iata}} with the caller's
 * forwarded bearer token: an airport (only the fields this service reads), 404 (no such airport: empty) and 503
 * (World busy: {@link AirportsUnavailableException}).
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "world-service", pactVersion = PactSpecVersion.V4)
class WorldHttpPactTest {

    static final String CONSUMER = "fleet-service";
    static final String TOKEN = "pact.consumer.token";
    static final String BEARER = "Bearer [A-Za-z0-9._-]+";

    @BeforeEach
    void signedIn() {
        Jwt jwt = Jwt.withTokenValue(TOKEN).header("alg", "HS256").claim("sub", "player").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void signedOut() {
        SecurityContextHolder.clearContext();
    }

    static RunwayCategories adapter(MockServer mockServer) {
        return PackagePrivate.construct(RunwayCategories.class,
                "com.airlinemanager.fleet.adapter.out.world.WorldRunwayCategories", RestClient.builder(),
                mockServer.getUrl(), Duration.ofSeconds(5));
    }

    @Pact(consumer = CONSUMER)
    V4Pact anAirport(PactDslWithProvider builder) {
        return builder.given("airport DXB exists")
                .uponReceiving("a request for airport DXB")
                .method("GET").path("/api/world/airports/DXB")
                .matchHeader("Authorization", BEARER, "Bearer " + TOKEN)
                .willRespondWith().status(200)
                .body(new PactDslJsonBody()
                        .stringValue("iata", "DXB")
                        .integerType("runwayCategory", 5))
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact anUnknownAirport(PactDslWithProvider builder) {
        return builder.given("airport ZZZ does not exist")
                .uponReceiving("a request for an unknown airport")
                .method("GET").path("/api/world/airports/ZZZ")
                .matchHeader("Authorization", BEARER, "Bearer " + TOKEN)
                .willRespondWith().status(404)
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact worldBusy(PactDslWithProvider builder) {
        return builder.given("the world data is busy")
                .uponReceiving("a request for an airport while the world data is busy")
                .method("GET").path("/api/world/airports/DXB")
                .matchHeader("Authorization", BEARER, "Bearer " + TOKEN)
                .willRespondWith().status(503)
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "anAirport")
    void anAirportIsRead(MockServer mockServer) {
        Optional<RunwayCategory> found = adapter(mockServer).categoryOf(Iata.parse("DXB"));

        assertThat(found).isPresent();
        RunwayCategory airport = found.get();
        assertThat(airport.value()).isEqualTo(5);
    }

    @Test
    @PactTestFor(pactMethod = "anUnknownAirport")
    void anUnknownAirportIsEmpty(MockServer mockServer) {
        assertThat(adapter(mockServer).categoryOf(Iata.parse("ZZZ"))).isEmpty();
    }

    @Test
    @PactTestFor(pactMethod = "worldBusy")
    void aBusyWorldIsUnavailable(MockServer mockServer) {
        assertThatThrownBy(() -> adapter(mockServer).categoryOf(Iata.parse("DXB")))
                .isInstanceOf(AirportsUnavailableException.class);
    }
}
