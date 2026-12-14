package com.airlinemanager.world.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.application.port.in.ListContinentsQuery;
import com.airlinemanager.world.application.port.in.ListCountriesQuery;
import com.airlinemanager.world.application.port.in.ListCountryAirportsQuery;
import com.airlinemanager.world.application.port.in.ContinentSummary;
import com.airlinemanager.world.application.port.in.CountrySummary;
import com.airlinemanager.world.config.SecurityConfig;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.exception.CountryNotFoundException;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.Iata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of world-service's HTTP interactions (round 9 brief P-d.1) for network, fleet and
 * operations: the real {@code WorldController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest},
 * the query ports stubbed per provider state. The JWT decoder is mocked so the consumer's example bearer token is
 * accepted while a request without one would still be refused (401). With {@code @WebMvcTest} the junit5spring
 * README requires {@link PactVerificationInvocationContextProvider}, not {@code PactVerificationSpringProvider}.
 * Round 10 (ADR 0034): also the frontend's {@code web-world-service.json}, whose state is the login of the pact
 * player ({@code player <uuid> is logged in}); world data is the same for every player.
 * Message interactions of the same files are verified by {@code WorldMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("world-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest(properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WorldHttpPactProviderTest {

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetGameClockQuery getClock;
    @MockBean ListAirportsQuery listAirports;
    @MockBean GetAirportQuery getAirport;
    @MockBean ListContinentsQuery listContinents;
    @MockBean ListCountriesQuery listCountries;
    @MockBean ListCountryAirportsQuery listCountryAirports;

    @BeforeEach
    void target(PactVerificationContext context) {
        given(jwtDecoder.decode(anyString())).willAnswer(invocation -> Jwt.withTokenValue(invocation.getArgument(0))
                .header("alg", "HS256").subject("22222222-3333-4444-5555-666666666666").build());
        context.setTarget(new MockMvcTestTarget(mockMvc));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("airport DXB exists")
    void dxbExists() {
        given(getAirport.getAirport(any())).willReturn(AirportView.of(WorldTestData.dxb(), AirportMarketRules.DEFAULT));
    }

    @State("airport ZZZ does not exist")
    void zzzDoesNotExist() {
        given(getAirport.getAirport(any())).willThrow(new AirportNotFoundException(Iata.parse("ZZZ")));
    }

    @State("the world data is busy")
    void worldBusy() {
        given(getAirport.getAirport(any())).willThrow(new PessimisticLockingFailureException("lock timeout"));
    }

    @State("player 11111111-2222-4333-8444-555555555555 is logged in")
    void webPlayerLoggedIn() {
        AirportView dxb = AirportView.of(WorldTestData.dxb(), AirportMarketRules.DEFAULT);
        given(listAirports.listAirports("dub")).willReturn(List.of(dxb));
        given(listContinents.listContinents()).willReturn(List.of(new ContinentSummary(Continent.AS, 48, 310)));
        given(listCountries.listCountries(Continent.AS)).willReturn(List.of(new CountrySummary(WorldTestData.AE, 6)));
        given(listCountryAirports.listAirports(CountryCode.parse("AE"))).willReturn(List.of(dxb));
        given(listCountryAirports.listAirports(CountryCode.parse("ZZ")))
                .willThrow(new CountryNotFoundException(CountryCode.parse("ZZ")));
    }
}
