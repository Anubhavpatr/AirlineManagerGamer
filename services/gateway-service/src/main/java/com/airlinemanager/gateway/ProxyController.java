package com.airlinemanager.gateway;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.Map;
import java.util.Optional;

/**
 * Hand-rolled reverse proxy: forwards {@code /api/<prefix>/**} to the owning service. The
 * downstream status, headers and body are passed through unchanged (a 409 stays a 409).
 * {@link SecurityConfig} has already validated the token on non-auth routes; the gateway forwards
 * {@code X-Player-Id} from its {@code sub} and drops any {@code X-Player-Id} the client sent.
 */
@RestController
public class ProxyController {

    public static final String PLAYER_ID_HEADER = "X-Player-Id";

    private final WebClient webClient;
    private final Map<String, String> routes;

    public ProxyController(WebClient downstreamWebClient, Map<String, String> gatewayRoutes) {
        this.webClient = downstreamWebClient;
        this.routes = gatewayRoutes;
    }

    @RequestMapping(
            value = {"/api/auth/**", "/api/players/**", "/api/wallets/**", "/api/home/**", "/api/world/**",
                    "/api/network/**", "/api/fleet/**", "/api/operations/**",
                    "/api/research/**", "/api/banking/**", "/api/progression/**", "/api/staff/**",
                    "/api/cargo/**"},
            method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE}
    )
    public Mono<ResponseEntity<byte[]>> proxy(ServerHttpRequest request,
                                              @RequestBody(required = false) byte[] body,
                                              @AuthenticationPrincipal Jwt jwt) {
        String path = request.getPath().value();
        Optional<String> baseUrl = routes.entrySet().stream()
                .filter(route -> path.startsWith(route.getKey()) || path.equals(stripSlash(route.getKey())))
                .map(Map.Entry::getValue)
                .findFirst();
        if (baseUrl.isEmpty()) {
            return Mono.just(ResponseEntity.status(HttpStatus.NOT_FOUND).build());
        }

        URI target = UriComponentsBuilder.fromHttpUrl(baseUrl.get())
                .path(path)
                .queryParams(request.getQueryParams())
                .build(true)
                .toUri();

        return webClient.method(request.getMethod())
                .uri(target)
                .headers(headers -> {
                    copyForwardableHeaders(request.getHeaders(), headers);
                    if (jwt != null) {
                        headers.set(PLAYER_ID_HEADER, jwt.getSubject());
                    }
                })
                .body(body == null ? Mono.empty() : Mono.just(body), byte[].class)
                .exchangeToMono(response -> response.toEntity(byte[].class));
    }

    private static String stripSlash(String prefix) {
        return prefix.substring(0, prefix.length() - 1);
    }

    private void copyForwardableHeaders(HttpHeaders source, HttpHeaders target) {
        source.forEach((name, values) -> {
            if (!HttpHeaders.HOST.equalsIgnoreCase(name) && !HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)
                    && !PLAYER_ID_HEADER.equalsIgnoreCase(name)) {
                target.addAll(name, values);
            }
        });
    }
}
