package com.airlinemanager.operations.adapter.out.world;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.application.port.out.AirportCatalogue;
import com.airlinemanager.operations.domain.exception.AirportsUnavailableException;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Optional;

/**
 * Anti-corruption layer over world-service's airports, used only by the audit request: maps World's
 * JSON into our {@link AirportSnapshot}. Forwards the caller's access token; runs on the request
 * thread, never in a transaction (run-time guard, ADR 0019 R2). World's {@code 404} → empty; any
 * other failure, or an answer without position or traffic stars → {@link AirportsUnavailableException}.
 * A missing {@code marketSize} (World before round 7) is 5. No cache: audits are rare.
 */
@Component
class WorldAirportCatalogue implements AirportCatalogue {

    private final RestClient restClient;

    WorldAirportCatalogue(RestClient.Builder builder,
                          @Value("${app.operations.world-url}") String worldUrl,
                          @Value("${app.operations.world-timeout:PT5S}") Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = builder.baseUrl(worldUrl).requestFactory(requestFactory).build();
    }

    @Override
    public Optional<AirportSnapshot> findByIata(Iata iata) {
        NoTransactionGuard.requireNoTransaction();
        try {
            return restClient.get()
                    .uri("/api/world/airports/{iata}", iata.code())
                    .headers(headers -> callerToken().ifPresent(headers::setBearerAuth))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                            return Optional.<AirportSnapshot>empty();
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new AirportsUnavailableException("world-service answered "
                                    + response.getStatusCode().value() + " for airport " + iata);
                        }
                        return Optional.of(toSnapshot(iata, response.bodyTo(WorldAirportV1.class)));
                    });
        } catch (RestClientException e) {
            throw new AirportsUnavailableException("Could not reach world-service for airport " + iata);
        }
    }

    static AirportSnapshot toSnapshot(Iata asked, WorldAirportV1 airport) {
        if (airport == null || airport.latitude() == null || airport.longitude() == null
                || airport.trafficStars() == null || !asked.code().equals(airport.iata())) {
            throw new AirportsUnavailableException("world-service sent an unexpected airport for " + asked);
        }
        try {
            return new AirportSnapshot(asked, airport.latitude(), airport.longitude(), airport.trafficStars(),
                    MarketSize.orDefault(airport.marketSize()));
        } catch (InvariantViolationException e) {
            throw new AirportsUnavailableException("world-service sent invalid data for " + asked + ": " + e.getMessage());
        }
    }

    private static Optional<String> callerToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof AbstractOAuth2TokenAuthenticationToken<?> token) {
            return Optional.of(token.getToken().getTokenValue());
        }
        return Optional.empty();
    }
}
