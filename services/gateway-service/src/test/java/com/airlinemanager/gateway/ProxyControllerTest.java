package com.airlinemanager.gateway;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Routing, status pass-through and JWT validation, against a JDK stub server that echoes the
 * path and the headers the gateway forwarded.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + ProxyControllerTest.SECRET,
        "app.jwt.issuer=airline-manager-auth"
})
class ProxyControllerTest {

    static final String SECRET = "gateway-test-secret-gateway-test-secret-1234";
    static HttpServer downstream;

    @BeforeAll
    static void startDownstream() throws IOException {
        downstream = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        downstream.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            String auth = String.valueOf(exchange.getRequestHeaders().getFirst("Authorization"));
            String playerId = String.valueOf(exchange.getRequestHeaders().getFirst("X-Player-Id"));
            byte[] body = ("{\"path\":\"" + path + "\",\"auth\":\"" + auth + "\",\"playerId\":\"" + playerId + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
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
        for (String service : new String[]{"auth", "player", "wallet", "home-view", "world", "network", "fleet", "operations", "research", "banking", "progression", "staff", "cargo"}) {
            registry.add("app.routes." + service + "-service-url", () -> url);
        }
    }

    static String token(String subject, String secret, String issuer) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer(issuer)
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    @Autowired WebTestClient client;

    @Test
    void forwardsPathQueryTokenAndPlayerIdFromTheToken() {
        String token = token("player-1", SECRET, "airline-manager-auth");

        client.get().uri("/api/players/me?x=1").header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/api/players/me?x=1")
                .jsonPath("$.auth").isEqualTo("Bearer " + token)
                .jsonPath("$.playerId").isEqualTo("player-1");
    }

    @Test
    void clientSuppliedPlayerIdIsReplacedByTheTokenSubject() {
        client.get().uri("/api/home/me")
                .header("Authorization", "Bearer " + token("player-1", SECRET, "airline-manager-auth"))
                .header("X-Player-Id", "someone-else")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.playerId").isEqualTo("player-1");
    }

    @Test
    void routesEveryService() {
        String token = "Bearer " + token("p", SECRET, "airline-manager-auth");
        for (String path : new String[]{"/api/wallets/me", "/api/home/me", "/api/players/me",
                "/api/world/clock", "/api/world/airports/DXB", "/api/network/routes",
                "/api/network/routes/0b8f6a7e-1111-2222-3333-444455556666", "/api/fleet/models",
                "/api/fleet/aircraft/0b8f6a7e-1111-2222-3333-444455556666", "/api/operations/routes",
                "/api/operations/results?days=7", "/api/research", "/api/research/GEN-LAB-1",
                "/api/research/lab", "/api/banking/banks", "/api/banking/loans", "/api/progression/standing",
                "/api/staff", "/api/staff/hiring/0b8f6a7e-1111-2222-3333-444455556666"}) {
            client.get().uri(path).header("Authorization", token).exchange()
                    .expectStatus().isOk()
                    .expectBody().jsonPath("$.path").isEqualTo(path);
        }
    }

    @Test
    void worldRoutesForwardTheSearchQuery() {
        client.get().uri("/api/world/airports?q=london")
                .header("Authorization", "Bearer " + token("p", SECRET, "airline-manager-auth"))
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/world/airports?q=london");
    }

    @Test
    void networkRoutesForwardEveryMethodWithTheTokensPlayerId() {
        String token = "Bearer " + token("player-1", SECRET, "airline-manager-auth");
        client.post().uri("/api/network/routes").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"from\":\"DXB\",\"to\":\"LHR\"}")
                .header("Authorization", token).header("X-Player-Id", "forged")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/api/network/routes")
                .jsonPath("$.playerId").isEqualTo("player-1");
        client.delete().uri("/api/network/routes/r-1").header("Authorization", token)
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/network/routes/r-1");
        client.get().uri("/api/network/routes").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void fleetRoutesForwardEveryMethodWithTheTokensPlayerId() {
        String token = "Bearer " + token("player-1", SECRET, "airline-manager-auth");
        client.post().uri("/api/fleet/aircraft").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"modelId\":\"KS-40\",\"economy\":48,\"business\":0,\"first\":0}")
                .header("Authorization", token).header("X-Player-Id", "forged")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/api/fleet/aircraft")
                .jsonPath("$.playerId").isEqualTo("player-1");
        client.put().uri("/api/fleet/aircraft/a-1/assignment").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"routeId\":\"r-1\",\"weeklyRotations\":7}").header("Authorization", token)
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/fleet/aircraft/a-1/assignment");
        client.delete().uri("/api/fleet/aircraft/a-1/assignment").header("Authorization", token)
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/fleet/aircraft/a-1/assignment");
        client.get().uri("/api/fleet/models?routeId=r-1").header("Authorization", token)
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/fleet/models?routeId=r-1");
        client.get().uri("/api/fleet/aircraft").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void protectedRoutesNeedAValidToken() {
        client.get().uri("/api/world/clock").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/home/me").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/home/me").header("Authorization", "Bearer " + token("p", "wrong-secret-wrong-secret-wrong-secret-12", "airline-manager-auth"))
                .exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/home/me").header("Authorization", "Bearer " + token("p", SECRET, "someone-else"))
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void authRoutesAreOpenAndCarryNoPlayerId() {
        client.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .header("X-Player-Id", "forged")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.playerId").isEqualTo("null");
    }

    @Test
    void downstreamErrorStatusIsPassedThroughNotTurnedInto500() {
        client.post().uri("/api/auth/conflict").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.path").isEqualTo("/api/auth/conflict");
    }

    @Test
    void unknownPathsAreDenied() {
        client.get().uri("/internal/anything").exchange().expectStatus().isUnauthorized();
    }
}
