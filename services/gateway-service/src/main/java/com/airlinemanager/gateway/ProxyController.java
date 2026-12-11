package com.airlinemanager.gateway;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Hand-rolled reverse proxy: forwards /api/auth/** to auth-service.
 * Replaced by routing to additional services as they come online.
 */
@RestController
public class ProxyController {

    private final WebClient authServiceWebClient;

    public ProxyController(WebClient authServiceWebClient) {
        this.authServiceWebClient = authServiceWebClient;
    }

    @RequestMapping(
            value = "/api/auth/**",
            method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE}
    )
    public Mono<ResponseEntity<byte[]>> proxyToAuthService(ServerHttpRequest request,
                                                             @RequestBody(required = false) byte[] body) {
        String downstreamPath = request.getPath().value();

        return authServiceWebClient.method(request.getMethod())
                .uri(uriBuilder -> uriBuilder.path(downstreamPath)
                        .queryParams(request.getQueryParams())
                        .build())
                .headers(headers -> copyForwardableHeaders(request.getHeaders(), headers))
                .body(body == null ? Mono.empty() : Mono.just(body), byte[].class)
                .retrieve()
                .toEntity(byte[].class);
    }

    private void copyForwardableHeaders(HttpHeaders source, HttpHeaders target) {
        source.forEach((name, values) -> {
            if (!HttpHeaders.HOST.equalsIgnoreCase(name) && !HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)) {
                target.addAll(name, values);
            }
        });
    }
}
