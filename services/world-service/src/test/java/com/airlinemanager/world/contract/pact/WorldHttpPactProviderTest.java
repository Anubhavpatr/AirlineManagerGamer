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
import com.airlinemanager.world.config.SecurityConfig;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of world-service's HTTP interactions (round 9 brief P-d.1) for network, fleet and
 * operations: the real {@code WorldController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest},
 * the query ports stubbed per provider state. The JWT decoder is mocked so the consumer's example bearer token is
 * accepted while a request without one would still be refused (401). With {@code @WebMvcTest} the junit5spring
 * README requires {@link PactVerificationInvocationContextProvider}, not {@code PactVerificationSpringProvider}.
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
}
