package com.airlinemanager.gateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/** Routes by prefix and passes downstream statuses/bodies through, using a JDK stub server. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProxyControllerTest {

    static HttpServer downstream;

    @BeforeAll
    static void startDownstream() throws IOException {
        downstream = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        downstream.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            String auth = String.valueOf(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = ("{\"path\":\"" + path + "\",\"auth\":\"" + auth + "\"}").getBytes(StandardCharsets.UTF_8);
            int status = path.contains("conflict") ? 409 : 200;
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        downstream.start();
    }

    @AfterAll
    static void stopDownstream() {
        downstream.stop(0);
    }

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + downstream.getAddress().getPort();
        registry.add("app.routes.auth-service-url", () -> url);
        registry.add("app.routes.player-service-url", () -> url);
        registry.add("app.routes.wallet-service-url", () -> url);
    }

    @Autowired WebTestClient client;

    @Test
    void forwardsPathQueryAndAuthorizationHeader() {
        client.get().uri("/api/players/me?x=1").header("Authorization", "Bearer abc")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/api/players/me?x=1")
                .jsonPath("$.auth").isEqualTo("Bearer abc");
    }

    @Test
    void routesWallets() {
        client.get().uri("/api/wallets/me").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/wallets/me");
    }

    @Test
    void downstreamErrorStatusIsPassedThroughNotTurnedInto500() {
        client.post().uri("/api/auth/conflict").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.path").isEqualTo("/api/auth/conflict");
    }
}
