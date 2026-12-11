package com.airlinemanager.network.adapter.out.world;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.Iata;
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
 * ADR 0005): maps World's JSON into the Network's own {@link AirportRef}.
 *
 * <ul>
 *   <li>Auth: forwards the caller's access token (world requires one). Lookups happen only inside a
 *       player's request, on the request thread (ADR 0008).</li>
 *   <li>Airports are reference data that change only by migration, so found airports are cached for
 *       the life of the process. "Not found" is not cached.</li>
 *   <li>World's {@code 404} → empty; any other failure → {@link AirportsUnavailableException}.</li>
 * </ul>
 */
@Component
class WorldAirportCatalogue implements AirportCatalogue {

    private final RestClient restClient;
    private final Map<Iata, AirportRef> cache = new ConcurrentHashMap<>();

    WorldAirportCatalogue(RestClient.Builder builder,
                          @Value("${app.network.world-url}") String worldUrl,
                          @Value("${app.network.world-timeout:PT5S}") Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = builder.baseUrl(worldUrl).requestFactory(requestFactory).build();
    }

    @Override
    public Optional<AirportRef> findByIata(Iata iata) {
        AirportRef cached = cache.get(iata);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<AirportRef> found = fetch(iata);
        found.ifPresent(airport -> cache.put(iata, airport));
        return found;
    }

    private Optional<AirportRef> fetch(Iata iata) {
        try {
            return restClient.get()
                    .uri("/api/world/airports/{iata}", iata.code())
                    .headers(headers -> callerToken().ifPresent(headers::setBearerAuth))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                            return Optional.<AirportRef>empty();
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new AirportsUnavailableException("world-service answered "
                                    + response.getStatusCode().value() + " for airport " + iata);
                        }
                        return Optional.of(toAirportRef(iata, response.bodyTo(WorldAirportV1.class)));
                    });
        } catch (RestClientException e) {
            throw new AirportsUnavailableException("Could not reach world-service for airport " + iata);
        }
    }

    /** The mapping: World's airport → our snapshot. Anything unexpected means World is not usable right now. */
    static AirportRef toAirportRef(Iata asked, WorldAirportV1 airport) {
        if (airport == null || airport.latitude() == null || airport.longitude() == null
                || !asked.code().equals(airport.iata())) {
            throw new AirportsUnavailableException("world-service sent an unexpected airport for " + asked);
        }
        try {
            return new AirportRef(asked, new Coordinates(airport.latitude(), airport.longitude()));
        } catch (InvariantViolationException e) {
            throw new AirportsUnavailableException("world-service sent invalid coordinates for " + asked);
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
