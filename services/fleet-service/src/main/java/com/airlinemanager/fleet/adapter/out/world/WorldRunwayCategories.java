package com.airlinemanager.fleet.adapter.out.world;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.application.port.out.RunwayCategories;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-corruption layer over world-service's airports ({@code GET /api/world/airports/{iata}},
 * ADR 0005): maps World's {@code runwayCategory} into Fleet's own {@link RunwayCategory}.
 *
 * <ul>
 *   <li>Auth: forwards the caller's access token (world requires one). Lookups happen only inside a
 *       player's request, on the request thread (ADR 0011).</li>
 *   <li>Categories derive from reference data that changes only by migration, so found ones are
 *       cached for the life of the process. "Not found" is not cached.</li>
 *   <li>World's {@code 404} → empty; anything else (down, 5xx, no or invalid {@code runwayCategory})
 *       → {@link AirportsUnavailableException}.</li>
 * </ul>
 */
@Component
class WorldRunwayCategories implements RunwayCategories {

    private final RestClient restClient;
    private final Map<Iata, RunwayCategory> cache = new ConcurrentHashMap<>();

    WorldRunwayCategories(RestClient.Builder builder,
                          @Value("${app.fleet.world-url}") String worldUrl,
                          @Value("${app.fleet.world-timeout:PT5S}") Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = builder.baseUrl(worldUrl).requestFactory(requestFactory).build();
    }

    @Override
    public Optional<RunwayCategory> categoryOf(Iata iata) {
        NoTransactionGuard.requireNoTransaction(); // before the cache too, so misuse always shows
        RunwayCategory cached = cache.get(iata);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<RunwayCategory> found = fetch(iata);
        found.ifPresent(category -> cache.put(iata, category));
        return found;
    }

    private Optional<RunwayCategory> fetch(Iata iata) {
        try {
            return restClient.get()
                    .uri("/api/world/airports/{iata}", iata.code())
                    .headers(headers -> callerToken().ifPresent(headers::setBearerAuth))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                            return Optional.<RunwayCategory>empty();
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new AirportsUnavailableException("world-service answered "
                                    + response.getStatusCode().value() + " for airport " + iata);
                        }
                        return Optional.of(toRunwayCategory(iata, response.bodyTo(WorldAirportV1.class)));
                    });
        } catch (RestClientException e) {
            throw new AirportsUnavailableException("Could not reach world-service for airport " + iata);
        }
    }

    /** The mapping: World's airport → our category. Anything unexpected means World is not usable right now. */
    static RunwayCategory toRunwayCategory(Iata asked, WorldAirportV1 airport) {
        if (airport == null || airport.runwayCategory() == null || !asked.code().equals(airport.iata())) {
            throw new AirportsUnavailableException("world-service sent no runway category for " + asked);
        }
        try {
            return new RunwayCategory(airport.runwayCategory());
        } catch (InvariantViolationException e) {
            throw new AirportsUnavailableException("world-service sent an invalid runway category for " + asked);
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
