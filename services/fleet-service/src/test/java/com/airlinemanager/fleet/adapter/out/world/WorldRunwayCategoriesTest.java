package com.airlinemanager.fleet.adapter.out.world;

import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The anti-corruption layer against a JDK stub of world-service (runwayCategory is stubbed: Agent 2 adds it). */
class WorldRunwayCategoriesTest {

    HttpServer world;
    final List<String> requests = new CopyOnWriteArrayList<>();
    WorldRunwayCategories categories;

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
                        {"iata":"DXB","name":"Dubai International Airport","runwayMeters":4447,"runwayCategory":10}"""; }
                case "OLD" -> { status = 200; body = "{\"iata\":\"OLD\",\"runwayMeters\":3000}"; }
                case "BIG" -> { status = 200; body = "{\"iata\":\"BIG\",\"runwayCategory\":11}"; }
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
        categories = new WorldRunwayCategories(RestClient.builder(),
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
    void readsTheCategoryForwardsTheTokenAndCaches() {
        assertThat(categories.categoryOf(new Iata("DXB"))).contains(new RunwayCategory(10));
        assertThat(categories.categoryOf(new Iata("DXB"))).contains(new RunwayCategory(10));
        assertThat(requests).containsExactly("/api/world/airports/DXB Bearer caller-token");
    }

    @Test
    void notFoundIsEmptyAndNotCached() {
        assertThat(categories.categoryOf(new Iata("XXX"))).isEmpty();
        assertThat(categories.categoryOf(new Iata("XXX"))).isEmpty();
        assertThat(requests).hasSize(2);
    }

    @Test
    void anythingElseIsUnavailable() {
        assertThatThrownBy(() -> categories.categoryOf(new Iata("OLD"))).isInstanceOf(AirportsUnavailableException.class);
        assertThatThrownBy(() -> categories.categoryOf(new Iata("BIG"))).isInstanceOf(AirportsUnavailableException.class);
        assertThatThrownBy(() -> categories.categoryOf(new Iata("OOP"))).isInstanceOf(AirportsUnavailableException.class);
        world.stop(0);
        assertThatThrownBy(() -> categories.categoryOf(new Iata("LHR"))).isInstanceOf(AirportsUnavailableException.class);
    }

    @Test
    void refusesToRunInsideADatabaseTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> categories.categoryOf(new Iata("DXB")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Remote call inside a database transaction");
            assertThat(requests).isEmpty();
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }
}
