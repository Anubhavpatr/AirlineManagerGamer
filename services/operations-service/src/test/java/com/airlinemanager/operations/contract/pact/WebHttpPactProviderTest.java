package com.airlinemanager.operations.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.operations.application.port.in.ChangeFaresUseCase;
import com.airlinemanager.operations.application.port.in.ChangeServiceSettingUseCase;
import com.airlinemanager.operations.application.port.in.ChangeSpendingLevelUseCase;
import com.airlinemanager.operations.application.port.in.GetServicesQuery;
import com.airlinemanager.operations.application.port.in.ServicesView;
import com.airlinemanager.operations.application.port.in.CharacteristicsView;
import com.airlinemanager.operations.application.port.in.GetCharacteristicsQuery;
import com.airlinemanager.operations.application.port.in.GetMarketsQuery;
import com.airlinemanager.operations.application.port.in.GetResultsQuery;
import com.airlinemanager.operations.application.port.in.GetStudyQuery;
import com.airlinemanager.operations.application.port.in.MarketView;
import com.airlinemanager.operations.application.port.in.RequestAuditUseCase;
import com.airlinemanager.operations.application.port.in.RequestSimulationUseCase;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.application.port.in.GetForecastQuery;
import com.airlinemanager.operations.config.SecurityConfig;
import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.forecast.StructuralForecast;
import com.airlinemanager.operations.domain.exception.FareChangeCooldownException;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.exception.RouteClosedException;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.exception.ServiceSettingLockedException;
import com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException;
import com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException;
import com.airlinemanager.operations.domain.exception.StudyNotFoundException;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.CharacteristicBonusRules;
import com.airlinemanager.operations.domain.model.CharacteristicsRule;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.PassengerService;
import com.airlinemanager.operations.domain.model.ServiceCatalogue;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.operations.domain.model.ServiceSide;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.operations.domain.model.StudyResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.ESTIMATOR;
import static com.airlinemanager.operations.domain.Fixtures.FROM;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY_10;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.PRICING;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static com.airlinemanager.operations.domain.Fixtures.TO;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static com.airlinemanager.operations.domain.Fixtures.openMarket;
import static com.airlinemanager.operations.domain.Fixtures.segment;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-operations-service.json} (ADR 0034, round 10 brief
 * P10-b): the real {@code OperationsController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest},
 * the ports stubbed for the state's player with views built from the domain {@code Fixtures} (route
 * 33333333-..., AAA-BBB). Message interactions are verified by {@code OperationsMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("operations-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest(properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WebHttpPactProviderTest {

    static final String PLAYER_ID = "11111111-2222-4333-8444-555555555555";
    static final PlayerId PLAYER = PlayerId.of(PLAYER_ID);
    static final String LOGGED_IN = "player " + PLAYER_ID + " is logged in";
    static final Instant CHANGEABLE = Instant.parse("2026-12-15T10:00:00Z");
    static final Fares REFERENCE = new Fares(130, 338, 585);
    static final StudyId STUDY = StudyId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9eaa");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetMarketsQuery markets;
    @MockBean ChangeFaresUseCase changeFares;
    @MockBean RequestSimulationUseCase simulations;
    @MockBean RequestAuditUseCase audits;
    @MockBean GetStudyQuery studies;
    @MockBean GetResultsQuery results;
    @MockBean GetCharacteristicsQuery characteristics;
    @MockBean ChangeSpendingLevelUseCase spending;
    @MockBean GetServicesQuery services;
    @MockBean ChangeServiceSettingUseCase changeService;
    @MockBean GetForecastQuery forecast; // round 12 part 2 (finance agent)

    @BeforeEach
    void target(PactVerificationContext context) {
        given(jwtDecoder.decode(anyString())).willAnswer(invocation -> Jwt.withTokenValue(invocation.getArgument(0))
                .header("alg", "HS256").subject(PLAYER_ID).build());
        context.setTarget(new MockMvcTestTarget(mockMvc));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State(LOGGED_IN + " and has a route market AAA-BBB")
    void market() {
        MarketView view = market(CHANGEABLE);
        given(markets.listMarkets(PLAYER)).willReturn(List.of(view));
        given(markets.getMarket(PLAYER, ROUTE)).willReturn(view);
        RouteId missing = RouteId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e96");
        given(markets.getMarket(PLAYER, missing)).willThrow(new RouteMarketNotFoundException(missing));
        given(changeFares.changeFares(PLAYER, ROUTE, REFERENCE)).willReturn(view);
        given(simulations.requestSimulation(PLAYER, ROUTE, new Fares(100, 300, 500)))
                .willReturn(StudyView.of(simulation(), MONDAY));
        MarketStudy audit = MarketStudy.requestAudit(STUDY, PLAYER, airport("DXB"), airport("LHR"), PRICING,
                RequestId.newId(), NOW);
        given(audits.requestAudit(PLAYER, new Iata("DXB"), new Iata("LHR"))).willReturn(StudyView.of(audit, MONDAY));
        StudyId missingStudy = StudyId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e95");
        given(studies.getStudy(PLAYER, missingStudy)).willThrow(new StudyNotFoundException(missingStudy));
    }

    @State(LOGGED_IN + " and has a route market AAA-BBB whose fares may change now")
    void marketChangeableNow() {
        given(markets.listMarkets(PLAYER)).willReturn(List.of(market(null)));
    }

    @State(LOGGED_IN + " and cannot change some things")
    void cannotChange() {
        given(changeFares.changeFares(PLAYER, ROUTE, new Fares(10, 338, 585)))
                .willThrow(new FareOutOfRangeException("too low"));
        given(changeFares.changeFares(PLAYER, ROUTE, new Fares(140, 338, 585)))
                .willThrow(new FareChangeCooldownException(ROUTE, CHANGEABLE));
        given(changeFares.changeFares(PLAYER, ROUTE, new Fares(150, 338, 585)))
                .willThrow(new RouteClosedException(ROUTE));
        given(spending.changeSpendingLevel(PLAYER, 501)).willThrow(new SpendingOutOfRangeException(501));
        given(spending.changeSpendingLevel(PLAYER, 10)).willThrow(new SpendingChangeCooldownException(CHANGEABLE));
    }

    @State(LOGGED_IN + " and has a completed simulation")
    void completedSimulation() {
        MarketStudy study = simulation();
        study.confirmPayment(study.debitRequestId(), ESTIMATOR, List.of(), MONDAY, NOW);
        given(studies.getStudy(PLAYER, STUDY)).willReturn(StudyView.of(study, MONDAY.plusDays(2)));
    }

    @State(LOGGED_IN + " and has a completed audit")
    void completedAudit() {
        MarketStudy study = MarketStudy.requestAudit(STUDY, PLAYER, airport("AAA"), airport("BBB"), PRICING,
                RequestId.newId(), NOW);
        given(studies.getStudy(PLAYER, STUDY)).willReturn(new StudyView(study, MONDAY, 2L,
                StudyResult.Audit.of(TERMS, DEMAND)));
    }

    @State(LOGGED_IN + " and has a simulation waiting for payment")
    void pendingSimulation() {
        given(studies.getStudy(PLAYER, STUDY)).willReturn(StudyView.of(simulation(), MONDAY));
    }

    @State(LOGGED_IN + " and has a settled day")
    void settledDay() {
        given(results.latestResults(PLAYER, 7)).willReturn(List.of(DailyResult.settle(PLAYER, MONDAY,
                List.of(new RouteDayLine(ROUTE, 200, 26000, 9200)), 0, 1815, 1200, NOW)));
    }

    @State(LOGGED_IN + " and has characteristics")
    void characteristicsWithCooldown() {
        given(characteristics.characteristics(PLAYER)).willReturn(characteristicsView(MONDAY, CHANGEABLE));
    }

    @State(LOGGED_IN + " and may change its spending now")
    void spendingChangeableNow() {
        given(characteristics.characteristics(PLAYER)).willReturn(characteristicsView(MONDAY, null));
    }

    @State(LOGGED_IN + " and has no game day yet")
    void noGameDay() {
        given(characteristics.characteristics(PLAYER)).willReturn(characteristicsView(null, null));
    }

    // --- round 12 part 1 (brief T-h, training agent): the training block of the characteristics ---------

    @State(LOGGED_IN + " and has training points")
    void trainingPoints() {
        CharacteristicsRule rule = new CharacteristicsRule(CharacteristicBonusRules.defaults());
        SpendingLevel level = new SpendingLevel(-100);
        Map<Characteristic, Integer> allocated = Map.of(Characteristic.COMFORT, 40);
        Map<Characteristic, Integer> training = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            training.put(c, 0);
        }
        training.put(Characteristic.RELIABILITY, 20);
        training.put(Characteristic.SAFETY, 30);
        training.put(Characteristic.VALUE_FOR_MONEY, 10);
        var values = rule.compute(List.of(), level, allocated, Map.of(), training);
        given(characteristics.characteristics(PLAYER)).willReturn(new CharacteristicsView(MONDAY, level, CHANGEABLE,
                values, allocated, rule.effects(values, level), Map.of(), training));
    }

    // --- round 12 part 2 (brief M-e, finance agent): the structural forecast ----------------------------------
    // Today is MONDAY; the four days are Sunday (ACTUAL from its daily result, or ESTIMATE), Monday, Tuesday and the
    // Tuesday after next (today + 8), each with the same loan charges (1,815) and payroll (1,200) as the replicas.

    @State(LOGGED_IN + " and has a forecast")
    void forecastWithYesterdaysResult() {
        DailyResult sunday = DailyResult.settle(PLAYER, MONDAY.minusDays(1),
                List.of(new RouteDayLine(ROUTE, 200, 26000, 9200)), 0, 1815, 1200, NOW);
        given(forecast.forecast(PLAYER)).willReturn(new StructuralForecast(MONDAY, List.of(ForecastDay.actual(sunday),
                estimate(MONDAY), estimate(MONDAY.plusDays(1)), estimate(MONDAY.plusDays(8)))));
    }

    @State(LOGGED_IN + " and has a forecast without yesterday's result")
    void forecastWithoutYesterdaysResult() {
        given(forecast.forecast(PLAYER)).willReturn(new StructuralForecast(MONDAY, List.of(
                estimate(MONDAY.minusDays(1)), estimate(MONDAY), estimate(MONDAY.plusDays(1)),
                estimate(MONDAY.plusDays(8)))));
    }

    /** Same string as the characteristics' state (round 9); Pact runs every {@code @State} method of a name. */
    @State(LOGGED_IN + " and has no game day yet")
    void forecastWithoutGameDay() {
        given(forecast.forecast(PLAYER)).willReturn(StructuralForecast.none());
    }

    static ForecastDay estimate(LocalDate day) {
        return ForecastDay.estimate(day, List.of(new RouteDayLine(ROUTE, 210, 27300, 9400)), 1815, 1200);
    }

    // --- services (round 11 brief S-e; the frontend agent writes the interactions) -----------------------

    /** The state's services: {@code GET} answers it, a successful {@code PUT} replaces it with its pending change. */
    final AtomicReference<ServicesView> servicesNow = new AtomicReference<>();

    @State(LOGGED_IN + " and has default services")
    void defaultServices() {
        stubServices(new ServicesState(Map.of(), null, null, false, Set.of()));
    }

    @State(LOGGED_IN + " and has services with a pending change")
    void servicesWithAPendingChange() {
        stubServices(new ServicesState(Map.of(ServiceId.SEAT_PITCH, -1), ServiceId.LOUNGES, 1, true, Set.of()));
    }

    @State(LOGGED_IN + " and has the LOUNGES premium setting unlocked")
    void loungesPremiumUnlocked() {
        stubServices(new ServicesState(Map.of(), null, null, false, Set.of(ServiceId.LOUNGES)));
    }

    @State(LOGGED_IN + " and changed LOUNGES today")
    void changedLoungesToday() {
        stubServices(new ServicesState(Map.of(), ServiceId.LOUNGES, 1, true, Set.of()));
        given(changeService.changeSetting(eq(PLAYER), eq(ServiceId.LOUNGES), anyInt()))
                .willThrow(new ServiceChangeCooldownException(ServiceId.LOUNGES, CHANGEABLE));
    }

    /**
     * @param today          settings in force today (others 0)
     * @param pending        the service with a pending change (from tomorrow), or null
     * @param next           its pending setting
     * @param cooling        the pending service cannot change before {@link #CHANGEABLE}
     * @param premiumUnlocked services whose +2 is unlocked
     */
    record ServicesState(Map<ServiceId, Integer> today, ServiceId pending, Integer next, boolean cooling,
                         Set<ServiceId> premiumUnlocked) {
    }

    void stubServices(ServicesState state) {
        servicesNow.set(servicesView(state));
        given(services.services(PLAYER)).willAnswer(invocation -> servicesNow.get());
        given(changeService.changeSetting(eq(PLAYER), any(ServiceId.class), anyInt())).willAnswer(invocation -> {
            ServiceId service = invocation.getArgument(1);
            int setting = invocation.getArgument(2);
            if (ServiceCatalogue.isLocked(setting)
                    && !(setting > 0 && state.premiumUnlocked().contains(service))) {
                throw new ServiceSettingLockedException(service, ServiceSide.of(setting));
            }
            servicesNow.set(servicesView(new ServicesState(state.today(), service, setting, true,
                    state.premiumUnlocked())));
            return new ServiceSettingChange(PLAYER, service, MONDAY.plusDays(1), setting, CHANGEABLE.minusSeconds(86_400));
        });
    }

    static ServicesView servicesView(ServicesState state) {
        ServiceSettings today = new ServiceSettings(state.today());
        List<ServicesView.Line> lines = new ArrayList<>();
        for (PassengerService s : ServiceCatalogue.ALL) {
            ServiceId id = s.serviceId();
            boolean pending = id == state.pending();
            lines.add(new ServicesView.Line(id, s.group(), today.of(id), pending ? state.next() : null,
                    pending ? MONDAY.plusDays(1) : null, pending && state.cooling() ? CHANGEABLE : null, false,
                    state.premiumUnlocked().contains(id)));
        }
        return new ServicesView(MONDAY, lines, new EnumMap<>(today.points()), today.costPerPassenger());
    }

    static MarketView market(Instant faresChangeableAt) {
        return new MarketView(ROUTE, FROM, TO, 1000, ESTIMATOR.estimate(TERMS, REFERENCE,
                List.of(segment(TWICE_A_WEEK, Instant.parse("2026-01-01T00:00:00Z")))), faresChangeableAt);
    }

    static MarketStudy simulation() {
        return MarketStudy.requestSimulation(STUDY, openMarket(MONDAY_10), new Fares(100, 300, 500), DEMAND, PRICING,
                RequestId.newId(), NOW);
    }

    static AirportSnapshot airport(String iata) {
        return new AirportSnapshot(new Iata(iata), 25.25, 55.36, 3, new MarketSize(10));
    }

    static CharacteristicsView characteristicsView(LocalDate gameDay, Instant changeableAt) {
        CharacteristicsRule rule = new CharacteristicsRule(CharacteristicBonusRules.defaults());
        SpendingLevel level = new SpendingLevel(-100);
        Map<Characteristic, Integer> allocated = Map.of(Characteristic.COMFORT, 40);
        var values = rule.compute(List.of(), level, allocated);
        return new CharacteristicsView(gameDay, level, changeableAt, values, allocated, rule.effects(values, level));
    }
}
