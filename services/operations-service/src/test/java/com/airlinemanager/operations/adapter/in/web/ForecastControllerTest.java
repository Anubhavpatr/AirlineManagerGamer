package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.GetForecastQuery;
import com.airlinemanager.operations.config.SecurityConfig;
import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.forecast.StructuralForecast;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Round 12 part 2 (brief M-d): {@code GET /api/operations/forecast} in its frozen shape. */
@WebMvcTest(value = ForecastController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class ForecastControllerTest {

    @Autowired MockMvc mvc;
    @MockBean GetForecastQuery forecast;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get("/api/operations/forecast")).andExpect(status().isUnauthorized());
    }

    @Test
    void fourDaysWithYesterdayActual() throws Exception {
        DailyResult sunday = DailyResult.settle(PLAYER, MONDAY.minusDays(1),
                List.of(new RouteDayLine(ROUTE, 200, 26_000, 9_200)), 0, 1_815, 1_200, NOW);
        ForecastDay estimate = ForecastDay.estimate(MONDAY.plusDays(8),
                List.of(new RouteDayLine(ROUTE, 210, 27_300, 9_400)), 1_815, 1_200);
        given(forecast.forecast(PLAYER)).willReturn(new StructuralForecast(MONDAY, List.of(ForecastDay.actual(sunday),
                ForecastDay.estimate(MONDAY, List.of(), 1_815, 1_200),
                ForecastDay.estimate(MONDAY.plusDays(1), List.of(), 1_815, 1_200), estimate)));
        mvc.perform(get("/api/operations/forecast").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").value("2026-12-14"))
                .andExpect(jsonPath("$.days.length()").value(4))
                .andExpect(jsonPath("$.days[0].gameDay").value("2026-12-13"))
                .andExpect(jsonPath("$.days[0].kind").value("ACTUAL"))
                .andExpect(jsonPath("$.days[0].turnover").value(26_000))
                .andExpect(jsonPath("$.days[0].flightCosts").value(9_200))
                .andExpect(jsonPath("$.days[0].loanCharges").value(1_815))
                .andExpect(jsonPath("$.days[0].payroll").value(1_200))
                .andExpect(jsonPath("$.days[0].structuralProfit").value(13_785))
                .andExpect(jsonPath("$.days[1].kind").value("ESTIMATE"))
                .andExpect(jsonPath("$.days[1].structuralProfit").value(-3_015))
                .andExpect(jsonPath("$.days[3].gameDay").value("2026-12-22"))
                .andExpect(jsonPath("$.days[3].structuralProfit").value(14_885));
    }

    @Test
    void noGameDayYet() throws Exception {
        given(forecast.forecast(PLAYER)).willReturn(StructuralForecast.none());
        mvc.perform(get("/api/operations/forecast").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").isEmpty())
                .andExpect(jsonPath("$.days.length()").value(0));
    }
}
