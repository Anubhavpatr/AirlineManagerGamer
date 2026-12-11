package com.airlinemanager.network.adapter.out.world;

import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.Iata;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The anti-corruption layer against a JDK stub of world-service. */
class WorldAirportCatalogueTest {

    HttpServer world;
    final List<String> requests = new CopyOnWriteArrayList<>();
    WorldAirportCatalogue catalogue;

    @BeforeEach
    void start() throws IOException {
        world = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        world.createContext("/api/world/airports/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requests.add(path + " " + exchange.getRequestHeaders().getFirst("Authorization"));
            String iata = path.substring(path.lastIndexOf('/') + 1);
            int status;
            String body;
            switch (iata) {
                case "DXB" -> { status = 200; body = """
                        {"iata":"DXB","name":"Dubai International Airport","city":"Dubai","countryCode":"AE",
                         "latitude":25.2528,"longitude":55.3644,"runwayMeters":4447}"""; }
                case "BAD" -> { status = 200; body = "{\"iata\":\"BAD\",\"latitude\":123,\"longitude\":0}"; }
                case "OOP" -> { status = 500; body = "{}"; }
                default -> { status = 404; body = "{\"code\":\"world.airport_not_found\"}"; }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        world.start();
        catalogue = new WorldAirportCatalogue(RestClient.builder(),
                "http://localhost:" + world.getAddress().getPort(), Duration.ofSeconds(2));
        Jwt jwt = Jwt.withTokenValue("caller-token").header("alg", "HS256").subject("p")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void stop() {
        SecurityContextHolder.clearContext();
        world.stop(0);
    }

    @Test
    void mapsWorldsAirportAndForwardsTheCallersToken() {
        Optional<AirportRef> dxb = catalogue.findByIata(new Iata("DXB"));

        assertThat(dxb).contains(new AirportRef(new Iata("DXB"), new Coordinates(25.2528, 55.3644)));
        assertThat(requests).containsExactly("/api/world/airports/DXB Bearer caller-token");
    }

    @Test
    void foundAirportsAreCachedForTheProcessLifetime() {
        catalogue.findByIata(new Iata("DXB"));
        catalogue.findByIata(new Iata("DXB"));

        assertThat(requests).hasSize(1);
    }

    @Test
    void notFoundIsEmptyAndNotCached() {
        assertThat(catalogue.findByIata(new Iata("XXX"))).isEmpty();
        assertThat(catalogue.findByIata(new Iata("XXX"))).isEmpty();
        assertThat(requests).hasSize(2);
    }

    @Test
    void serverErrorsAndNonsenseAreUnavailable() {
        assertThatThrownBy(() -> catalogue.findByIata(new Iata("OOP")))
                .isInstanceOf(AirportsUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "network.airports_unavailable");
        assertThatThrownBy(() -> catalogue.findByIata(new Iata("BAD"))).isInstanceOf(AirportsUnavailableException.class);
    }

    @Test
    void unreachableWorldIsUnavailable() {
        world.stop(0);
        assertThatThrownBy(() -> catalogue.findByIata(new Iata("LHR"))).isInstanceOf(AirportsUnavailableException.class);
    }

    @Test
    void anAirportWithAnotherCodeIsRejected() {
        assertThatThrownBy(() -> WorldAirportCatalogue.toAirportRef(new Iata("LHR"),
                new WorldAirportV1("DXB", 25.0, 55.0))).isInstanceOf(AirportsUnavailableException.class);
    }
}
