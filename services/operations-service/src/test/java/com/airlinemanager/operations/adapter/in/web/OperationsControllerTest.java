package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.ChangeFaresUseCase;
import com.airlinemanager.operations.application.port.in.GetMarketsQuery;
import com.airlinemanager.operations.application.port.in.GetResultsQuery;
import com.airlinemanager.operations.application.port.in.GetStudyQuery;
import com.airlinemanager.operations.application.port.in.MarketView;
import com.airlinemanager.operations.application.port.in.RequestAuditUseCase;
import com.airlinemanager.operations.application.port.in.RequestSimulationUseCase;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.config.SecurityConfig;
import com.airlinemanager.operations.domain.exception.AirportsUnavailableException;
import com.airlinemanager.operations.domain.exception.FareChangeCooldownException;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import com.airlinemanager.operations.domain.model.StudyId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.ESTIMATOR;
import static com.airlinemanager.operations.domain.Fixtures.FROM;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY_10;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PRICING;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static com.airlinemanager.operations.domain.Fixtures.TO;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static com.airlinemanager.operations.domain.Fixtures.openMarket;
import static com.airlinemanager.operations.domain.Fixtures.segment;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = OperationsController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class OperationsControllerTest {

    static final Fares REFERENCE = new Fares(130, 338, 585);
    static final Instant CHANGEABLE = Instant.parse("2026-12-15T10:00:00Z");
    static final MarketView VIEW = new MarketView(ROUTE, FROM, TO, 1000,
            ESTIMATOR.estimate(TERMS, REFERENCE, List.of(segment(TWICE_A_WEEK, Instant.parse("2026-01-01T00:00:00Z")))),
            CHANGEABLE);

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    @Autowired MockMvc mvc;
    @MockBean GetMarketsQuery getMarkets;
    @MockBean ChangeFaresUseCase changeFares;
    @MockBean RequestSimulationUseCase requestSimulation;
    @MockBean RequestAuditUseCase requestAudit;
    @MockBean GetStudyQuery getStudy;
    @MockBean GetResultsQuery getResults;
    @MockBean com.airlinemanager.operations.application.port.in.GetCharacteristicsQuery getCharacteristics;
    @MockBean com.airlinemanager.operations.application.port.in.ChangeSpendingLevelUseCase changeSpending;

    @Test
    void theMarketListHasThePerClassFiguresButNoAircraft() throws Exception {
        given(getMarkets.listMarkets(PLAYER)).willReturn(List.of(VIEW));

        mvc.perform(get("/api/operations/routes").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].routeId").value(ROUTE.toString()))
                .andExpect(jsonPath("$[0].from").value("AAA"))
                .andExpect(jsonPath("$[0].to").value("BBB"))
                .andExpect(jsonPath("$[0].distanceKm").value(1000))
                .andExpect(jsonPath("$[0].fares.economy").value(130))
                .andExpect(jsonPath("$[0].referenceFares.first").value(585))
                .andExpect(jsonPath("$[0].demandPerDay.economy").value(857))
                .andExpect(jsonPath("$[0].offeredSeatsPerDay.economy").value(28))
                .andExpect(jsonPath("$[0].loadFactor.economy").value(1.0))
                .andExpect(jsonPath("$[0].estimatedDailyProfit").value(4800))
                .andExpect(jsonPath("$[0].faresChangeableAt").value("2026-12-15T10:00:00Z"))
                .andExpect(jsonPath("$[0].aircraft").doesNotExist());
    }

    @Test
    void oneMarketListsItsAircraft() throws Exception {
        given(getMarkets.getMarket(PLAYER, ROUTE)).willReturn(VIEW);

        mvc.perform(get("/api/operations/routes/" + ROUTE).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aircraft[0].departuresPerWeek").value(2))
                .andExpect(jsonPath("$.aircraft[0].estimatedDailyProfit").value(4800));
    }

    @Test
    void aMalformedOrForeignRouteIs404() throws Exception {
        mvc.perform(get("/api/operations/routes/not-a-uuid").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("operations.route_market_not_found"));
        given(getMarkets.getMarket(any(), any())).willThrow(new RouteMarketNotFoundException(ROUTE));
        mvc.perform(get("/api/operations/routes/" + ROUTE).with(player()))
                .andExpect(status().isNotFound());
    }

    @Test
    void changingFaresAnswersTheNewView() throws Exception {
        given(changeFares.changeFares(PLAYER, ROUTE, new Fares(100, 300, 500))).willReturn(VIEW);

        mvc.perform(put("/api/operations/routes/" + ROUTE + "/fares").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":100,\"business\":300,\"first\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routeId").value(ROUTE.toString()));
    }

    @Test
    void fareErrorsHaveTheirStatusAndCode() throws Exception {
        willThrow(new FareOutOfRangeException("too low")).given(changeFares).changeFares(any(), any(), any());
        mvc.perform(put("/api/operations/routes/" + ROUTE + "/fares").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":10,\"business\":300,\"first\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("operations.fare_out_of_range"));

        willThrow(new FareChangeCooldownException(ROUTE, CHANGEABLE)).given(changeFares).changeFares(any(), any(), any());
        mvc.perform(put("/api/operations/routes/" + ROUTE + "/fares").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":100,\"business\":300,\"first\":500}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("operations.fare_change_cooldown"))
                .andExpect(jsonPath("$.changeableAt").value("2026-12-15T10:00:00Z"));
    }

    @Test
    void aMissingOrZeroFareIsABadRequest() throws Exception {
        mvc.perform(put("/api/operations/routes/" + ROUTE + "/fares").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":100,\"business\":300}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(put("/api/operations/routes/" + ROUTE + "/fares").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":0,\"business\":300,\"first\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("operations.fare_out_of_range"));
        verifyNoInteractions(changeFares);
    }

    @Test
    void aSimulationIs202WithItsIdStatusAndCost() throws Exception {
        MarketStudy study = MarketStudy.requestSimulation(StudyId.newId(), openMarket(MONDAY_10),
                new Fares(100, 300, 500), DEMAND, PRICING, RequestId.newId(), NOW);
        given(requestSimulation.requestSimulation(PLAYER, ROUTE, new Fares(100, 300, 500)))
                .willReturn(StudyView.of(study, MONDAY));

        mvc.perform(post("/api/operations/routes/" + ROUTE + "/simulations").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":100,\"business\":300,\"first\":500}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.studyId").value(study.id().toString()))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.cost").value(5000))
                .andExpect(jsonPath("$.baseCost").value(5000))
                .andExpect(jsonPath("$.discountPercent").value(0));
    }

    /** Round 8 (ADR 0028): the 202 and the study show the fee before the research discount and the discount. */
    @Test
    void aDiscountedSimulationShowsBaseCostAndPercent() throws Exception {
        MarketStudy study = MarketStudy.requestSimulation(StudyId.newId(), openMarket(MONDAY_10),
                new Fares(100, 300, 500), DEMAND, PRICING,
                new com.airlinemanager.operations.domain.model.StudyDiscount(45), RequestId.newId(), NOW);
        given(requestSimulation.requestSimulation(PLAYER, ROUTE, new Fares(100, 300, 500)))
                .willReturn(StudyView.of(study, MONDAY));
        given(getStudy.getStudy(PLAYER, study.id())).willReturn(StudyView.of(study, MONDAY));

        mvc.perform(post("/api/operations/routes/" + ROUTE + "/simulations").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":100,\"business\":300,\"first\":500}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.cost").value(2750))
                .andExpect(jsonPath("$.baseCost").value(5000))
                .andExpect(jsonPath("$.discountPercent").value(45));
        mvc.perform(get("/api/operations/studies/" + study.id()).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cost").value(2750))
                .andExpect(jsonPath("$.baseCost").value(5000))
                .andExpect(jsonPath("$.discountPercent").value(45));
    }

    @Test
    void aCompletedStudyShowsItsResultAndAge() throws Exception {
        MarketStudy study = MarketStudy.requestSimulation(StudyId.newId(), openMarket(MONDAY_10),
                new Fares(100, 300, 500), DEMAND, PRICING, RequestId.newId(), NOW);
        study.confirmPayment(study.debitRequestId(), ESTIMATOR, List.of(), MONDAY, NOW);
        given(getStudy.getStudy(PLAYER, study.id())).willReturn(StudyView.of(study, MONDAY.plusDays(2)));

        mvc.perform(get("/api/operations/studies/" + study.id()).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("SIMULATION"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.gameDay").value("2026-12-14"))
                .andExpect(jsonPath("$.ageGameDays").value(2))
                .andExpect(jsonPath("$.result.fares.economy").value(100))
                .andExpect(jsonPath("$.result.demandPerDay.economy").exists());
    }

    @Test
    void anAuditIs202AndWorldTroubleIs503() throws Exception {
        given(requestAudit.requestAudit(PLAYER, new Iata("DXB"), new Iata("LHR")))
                .willThrow(new AirportsUnavailableException("down"));
        mvc.perform(post("/api/operations/audits").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"dxb\",\"to\":\"LHR\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("operations.airports_unavailable"));
    }

    @Test
    void resultsAreNewestFirstWithTheirLines() throws Exception {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26000, 9200)), 0, NOW);
        given(getResults.latestResults(PLAYER, 7)).willReturn(List.of(result));

        mvc.perform(get("/api/operations/results").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].gameDay").value("2026-12-14"))
                .andExpect(jsonPath("$[0].revenue").value(26000))
                .andExpect(jsonPath("$[0].costs").value(9200))
                .andExpect(jsonPath("$[0].profit").value(16800))
                .andExpect(jsonPath("$[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$[0].lines[0].passengers").value(200))
                .andExpect(jsonPath("$[0].loanCharges").value(0))
                .andExpect(jsonPath("$[0].structuralProfit").value(16800));
    }

    @Test
    void resultsCarryLoanChargesAndTheStructuralProfit() throws Exception {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26000, 9200)), 0,
                1_815, NOW);
        given(getResults.latestResults(PLAYER, 7)).willReturn(List.of(result));
        mvc.perform(get("/api/operations/results").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].profit").value(16800))
                .andExpect(jsonPath("$[0].loanCharges").value(1815))
                .andExpect(jsonPath("$[0].structuralProfit").value(14985));
    }

    @Test
    void resultsCarryThePayroll() throws Exception {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, List.of(new RouteDayLine(ROUTE, 200, 26000, 9200)), 0,
                1_815, 3_840, NOW);
        given(getResults.latestResults(PLAYER, 7)).willReturn(List.of(result));
        mvc.perform(get("/api/operations/results").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].profit").value(16800))
                .andExpect(jsonPath("$[0].loanCharges").value(1815))
                .andExpect(jsonPath("$[0].payroll").value(3840))
                .andExpect(jsonPath("$[0].structuralProfit").value(11145));
    }

    static com.airlinemanager.operations.application.port.in.CharacteristicsView characteristicsView(int level,
                                                                                                    Instant changeableAt) {
        var rule = new com.airlinemanager.operations.domain.model.CharacteristicsRule(
                com.airlinemanager.operations.domain.model.CharacteristicBonusRules.defaults());
        var allocated = java.util.Map.of(com.airlinemanager.operations.domain.model.Characteristic.COMFORT, 40);
        var values = rule.compute(List.of(), new com.airlinemanager.operations.domain.model.SpendingLevel(level),
                allocated);
        var spending = new com.airlinemanager.operations.domain.model.SpendingLevel(level);
        return new com.airlinemanager.operations.application.port.in.CharacteristicsView(MONDAY, spending,
                changeableAt, values, java.util.Map.of(com.airlinemanager.operations.domain.model.Characteristic.COMFORT,
                40), rule.effects(values, spending));
    }

    @Test
    void characteristicsShowValuesResearchPointsAndBonuses() throws Exception {
        given(getCharacteristics.characteristics(PLAYER)).willReturn(characteristicsView(-100, null));
        mvc.perform(get("/api/operations/characteristics").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").value("2026-12-14"))
                .andExpect(jsonPath("$.spendingLevel").value(-100))
                .andExpect(jsonPath("$.spendingChangeableAt").doesNotExist())
                .andExpect(jsonPath("$.values.COMFORT").value(540))
                .andExpect(jsonPath("$.values.SAFETY").value(500))
                .andExpect(jsonPath("$.researchPoints.COMFORT").value(40))
                .andExpect(jsonPath("$.researchPoints.VALUE_FOR_MONEY").value(0))
                .andExpect(jsonPath("$.researchPoints.SAFETY").doesNotExist())
                .andExpect(jsonPath("$.bonuses.premiumPercent").value(0.8))
                .andExpect(jsonPath("$.bonuses.costPercent").value(-1.0))
                .andExpect(jsonPath("$.bonuses.extrasPerPassenger").value(0.0));
    }

    @Test
    void characteristicsShowTheServicesPartPerCharacteristic() throws Exception {
        var base = characteristicsView(-100, null);
        var services = new com.airlinemanager.operations.domain.model.ServiceSettings(java.util.Map.of(
                com.airlinemanager.operations.domain.model.ServiceId.LOUNGES, 1)).points();
        given(getCharacteristics.characteristics(PLAYER)).willReturn(
                new com.airlinemanager.operations.application.port.in.CharacteristicsView(base.gameDay(),
                        base.spendingLevel(), null, base.values(), base.researchPoints(), base.effects(), services));
        mvc.perform(get("/api/operations/characteristics").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services.COMFORT").value(14))
                .andExpect(jsonPath("$.services.VALUE_FOR_MONEY").value(-7))
                .andExpect(jsonPath("$.services.SAFETY").value(0))
                .andExpect(jsonPath("$.services.EXTRAS").value(0));
        given(getCharacteristics.characteristics(PLAYER)).willReturn(base);
        mvc.perform(get("/api/operations/characteristics").with(player()))
                .andExpect(jsonPath("$.services.COMFORT").value(0));
    }

    @Test
    void changingTheSpendingLevelAnswersTheCharacteristics() throws Exception {
        given(getCharacteristics.characteristics(PLAYER)).willReturn(characteristicsView(-100, CHANGEABLE));
        mvc.perform(put("/api/operations/spending").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":-100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spendingLevel").value(-100))
                .andExpect(jsonPath("$.spendingChangeableAt").value("2026-12-15T10:00:00Z"));
        org.mockito.Mockito.verify(changeSpending).changeSpendingLevel(PLAYER, -100);
    }

    @Test
    void spendingErrorsHaveTheirStatusAndCode() throws Exception {
        given(changeSpending.changeSpendingLevel(PLAYER, 501)).willThrow(
                new com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException(501));
        mvc.perform(put("/api/operations/spending").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":501}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("operations.spending_out_of_range"));
        given(changeSpending.changeSpendingLevel(PLAYER, 10)).willThrow(
                new com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException(CHANGEABLE));
        mvc.perform(put("/api/operations/spending").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":10}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("operations.spending_change_cooldown"))
                .andExpect(jsonPath("$.changeableAt").value("2026-12-15T10:00:00Z"));
        mvc.perform(put("/api/operations/spending").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void aBusyDatabaseIs503WithRetryAfter() throws Exception {
        given(getResults.latestResults(PLAYER, 7)).willThrow(new PessimisticLockingFailureException("lock timeout"));
        mvc.perform(get("/api/operations/results").with(player()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("system.busy"));
    }

    @Test
    void withoutATokenIs401() throws Exception {
        mvc.perform(get("/api/operations/routes")).andExpect(status().isUnauthorized());
    }
}
