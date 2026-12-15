package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.application.port.in.ChangeCargoServiceUseCase;
import com.airlinemanager.cargo.application.port.in.ChangeRateUseCase;
import com.airlinemanager.cargo.application.port.in.GetCargoQuery;
import com.airlinemanager.cargo.config.SecurityConfig;
import com.airlinemanager.cargo.domain.exception.CargoNotUnlockedException;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.support.CargoHarness;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The frozen HTTP contract of C-e, with the real use cases on in-memory ports. */
@WebMvcTest(value = CargoController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class CargoControllerTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final String ROUTE = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11";
    static final String RATE = "/api/cargo/routes/" + ROUTE + "/rate";

    @Autowired MockMvc mvc;
    @MockBean GetCargoQuery query;
    @MockBean ChangeRateUseCase changeRate;
    @MockBean ChangeCargoServiceUseCase changeService;

    final CargoHarness h = CargoHarness.started();

    @BeforeEach
    void realUseCases() {
        h.unlock(PLAYER).route(PLAYER, RouteId.of(ROUTE), "DXB", "LHR")
                .freighter(PLAYER, RouteId.of(ROUTE), new AircraftId(UUID.randomUUID())).at(0, "15:00");
        given(query.cargo(any())).willAnswer(i -> h.query.cargo(i.getArgument(0)));
        given(query.services(any())).willAnswer(i -> h.query.services(i.getArgument(0)));
        given(query.results(any(), anyInt())).willAnswer(i -> h.query.results(i.getArgument(0), i.getArgument(1)));
        given(changeRate.changeRate(any(), anyString(), any()))
                .willAnswer(i -> h.rates.changeRate(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
        given(changeService.change(any(), anyString(), any()))
                .willAnswer(i -> h.settings.change(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
    }

    org.springframework.test.web.servlet.ResultActions read(String path) throws Exception {
        return mvc.perform(get(path).with(jwt().jwt(j -> j.subject(PLAYER.toString()))));
    }

    org.springframework.test.web.servlet.ResultActions write(String path, String body) throws Exception {
        return mvc.perform(put(path).with(jwt().jwt(j -> j.subject(PLAYER.toString())))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    void refused(String path, String body, int status, String code) throws Exception {
        write(path, body).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get("/api/cargo")).andExpect(status().isUnauthorized());
        verifyNoInteractions(query);
    }

    @Test
    void cargoInTheFrozenShape() throws Exception {
        read("/api/cargo").andExpect(status().isOk()).andExpect(content().json("""
                {"unlocked":true,"gameDay":"2026-12-14","characteristics":{"TRANSIT":500,"COVERAGE":500},
                 "passengerDemandPenaltyBp":0,"routes":[{"routeId":"%s","from":"DXB","to":"LHR","distanceKm":5492,
                 "demandPerDay":140,"referenceRate":609,"rate":609,"nextRate":null,"rateChangeableAt":null,
                 "capacityPerDay":60,"freighters":1}]}""".formatted(ROUTE), true));
    }

    @Test
    void aRateChangeAnswersTheRouteAndThenWaits() throws Exception {
        write(RATE, "{\"rate\":700}").andExpect(status().isOk()).andExpect(jsonPath("$.rate").value(609))
                .andExpect(jsonPath("$.nextRate").value(700))
                .andExpect(jsonPath("$.rateChangeableAt").value("2026-12-15T15:00:00Z"));
        write(RATE, "{\"rate\":650}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("cargo.rate_change_cooldown"))
                .andExpect(jsonPath("$.changeableAt").value("2026-12-15T15:00:00Z"));
    }

    @Test
    void aRateThatIsNoWholeNumberInRangeIsRefused() throws Exception {
        for (String body : List.of("{}", "{\"rate\":null}", "{\"rate\":\"700\"}", "{\"rate\":700.5}",
                "{\"rate\":304}", "{\"rate\":1219}", "{\"rate\":99999999999999999999999}", "[]")) {
            refused(RATE, body, 400, "cargo.rate_out_of_range");
        }
        refused(RATE, "{", 400, "request.invalid");
        refused("/api/cargo/routes/nope/rate", "{\"rate\":700}", 404, "cargo.route_not_found");
    }

    @Test
    void servicesInTheFrozenShape() throws Exception {
        read("/api/cargo/services").andExpect(status().isOk())
                .andExpect(jsonPath("$.services.length()").value(6))
                .andExpect(content().json("""
                        {"points":{"TRANSIT":500,"COVERAGE":500},"passengerDemandPenaltyBp":0,"services":[
                         {"serviceId":"PRIORITY_RAMP","group":"HANDLING","characteristic":"TRANSIT","pointsPerStep":30,
                          "setting":0,"nextSetting":null,"effectiveFrom":null,"changeableAt":null,
                          "budgetUnlocked":false,"premiumUnlocked":false,"passengerDemandPerStepBp":0},
                         {"serviceId":"COLD_CHAIN"},{"serviceId":"BONDED_WAREHOUSE","passengerDemandPerStepBp":100},
                         {"serviceId":"BROKER_NETWORK","group":"COMMERCIAL"},{"serviceId":"RATE_DESK"},
                         {"serviceId":"NIGHT_FREIGHTER_SLOTS"}]}"""));
    }

    @Test
    void aServiceChangeAnswersTheServicesAndItsErrors() throws Exception {
        String ramp = "/api/cargo/services/PRIORITY_RAMP";
        refused(ramp, "{\"setting\":2}", 409, "cargo.setting_locked");
        for (String body : List.of("{}", "{\"setting\":3}", "{\"setting\":0.5}", "{\"setting\":\"1\"}")) {
            refused(ramp, body, 400, "cargo.invalid_setting");
        }
        refused("/api/cargo/services/NO_SUCH_SERVICE", "{\"setting\":1}", 404, "cargo.unknown_service");
        write(ramp, "{\"setting\":1}").andExpect(status().isOk())
                .andExpect(jsonPath("$.services[0].setting").value(0))
                .andExpect(jsonPath("$.services[0].nextSetting").value(1))
                .andExpect(jsonPath("$.services[0].effectiveFrom").value("2026-12-15"));
        write(ramp, "{\"setting\":-1}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("cargo.service_change_cooldown"))
                .andExpect(jsonPath("$.changeableAt").value("2026-12-15T15:00:00Z"));
    }

    @Test
    void resultsNewestFirst() throws Exception {
        h.at(1, "00:00").settle(PLAYER);
        h.at(2, "00:00").settle(PLAYER);
        read("/api/cargo/results").andExpect(status().isOk()).andExpect(content().json("""
                [{"gameDay":"2026-12-15","status":"PENDING","tonnes":120,"revenue":73080,"flightCosts":16776,
                  "serviceCost":0,"net":56304},{"gameDay":"2026-12-14"}]"""));
        verify(query).results(PLAYER, 7);
        read("/api/cargo/results?days=14").andExpect(status().isOk());
        for (String days : List.of("0", "15", "-1", "x", "")) {
            org.springframework.test.web.servlet.ResultActions answer = read("/api/cargo/results?days=" + days);
            if (!days.isEmpty()) { // an empty value means the default
                answer.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("cargo.invalid_days"));
            }
        }
    }

    @Test
    void lockedPlayersGetOneAnswer() throws Exception {
        willThrow(new CargoNotUnlockedException()).given(changeRate).changeRate(any(), anyString(), any());
        refused(RATE, "{}", 409, "cargo.not_unlocked");
    }

    @Test
    void aBusyDatabaseIs503WithRetryAfter() throws Exception {
        given(query.cargo(any())).willThrow(new PessimisticLockingFailureException("55P03"));
        read("/api/cargo").andExpect(status().isServiceUnavailable()).andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("system.busy"));
    }
}
