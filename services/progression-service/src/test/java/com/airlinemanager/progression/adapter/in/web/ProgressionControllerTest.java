package com.airlinemanager.progression.adapter.in.web;

import com.airlinemanager.progression.application.port.in.AllocateCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.CharacteristicPointsView;
import com.airlinemanager.progression.application.port.in.GetCharacteristicPointsQuery;
import com.airlinemanager.progression.application.port.in.GetRankingQuery;
import com.airlinemanager.progression.application.port.in.GetStandingQuery;
import com.airlinemanager.progression.application.port.in.RankingView;
import com.airlinemanager.progression.application.port.in.StandingView;
import com.airlinemanager.progression.config.SecurityConfig;
import com.airlinemanager.progression.domain.exception.CharacteristicCapException;
import com.airlinemanager.progression.domain.exception.InvalidCharacteristicException;
import com.airlinemanager.progression.domain.exception.InvalidPageException;
import com.airlinemanager.progression.domain.exception.InvalidPointsException;
import com.airlinemanager.progression.domain.exception.InvalidTierException;
import com.airlinemanager.progression.domain.exception.PointsUnavailableException;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = ProgressionController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class ProgressionControllerTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final PlayerId OTHER = PlayerId.of("77777777-7777-7777-7777-777777777777");
    static final LocalDate DAY = LocalDate.parse("2026-12-20");

    @Autowired
    MockMvc mvc;

    @MockBean
    GetStandingQuery standing;
    @MockBean
    GetRankingQuery ranking;
    @MockBean
    GetCharacteristicPointsQuery points;
    @MockBean
    AllocateCharacteristicPointsUseCase allocate;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    static CharacteristicPointsView pointsView() {
        return new CharacteristicPointsView(20, Map.of(Characteristic.VALUE_FOR_MONEY, 0, Characteristic.COMFORT, 30,
                Characteristic.RELIABILITY, 0, Characteristic.ONBOARD_EXPERIENCE, 0, Characteristic.EXTRAS, 0), 300, 10);
    }

    @Test
    void withoutATokenEverythingIs401() throws Exception {
        mvc.perform(get("/api/progression/standing")).andExpect(status().isUnauthorized());
        verifyNoInteractions(standing);
    }

    @Test
    void standing() throws Exception {
        given(standing.standing(PLAYER)).willReturn(new StandingView(2, Tier.REGIONAL, 20_000, DAY,
                SevenDays.window(List.of(), DAY), new StarRules.NextStar(3, 50_000)));
        mvc.perform(get("/api/progression/standing").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stars").value(2))
                .andExpect(jsonPath("$.tier").value("REGIONAL"))
                .andExpect(jsonPath("$.sevenDayAverage").value(20_000))
                .andExpect(jsonPath("$.gameDay").value("2026-12-20"))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[0].gameDay").value("2026-12-14"))
                .andExpect(jsonPath("$.days[0].structuralProfit").value(0))
                .andExpect(jsonPath("$.days[0].recorded").value(false))
                .andExpect(jsonPath("$.next.stars").value(3))
                .andExpect(jsonPath("$.next.threshold").value(50_000));
    }

    @Test
    void standingBeforeTheFirstResult() throws Exception {
        given(standing.standing(PLAYER)).willReturn(new StandingView(0, Tier.NONE, 0, null, List.of(),
                new StarRules.NextStar(1, 5_000)));
        mvc.perform(get("/api/progression/standing").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").isEmpty())
                .andExpect(jsonPath("$.days.length()").value(0))
                .andExpect(jsonPath("$.tier").value("NONE"))
                .andExpect(jsonPath("$.next.threshold").value(5_000));
    }

    @Test
    void ranking() throws Exception {
        RankingView.Line other = new RankingView.Line(1, OTHER, "Rich Air", 300_000, 5, Tier.CONTINENTAL);
        RankingView.Line me = new RankingView.Line(2, PLAYER, "My Air", 1_000, 0, Tier.NONE);
        given(ranking.ranking(eq(PLAYER), eq("CONTINENTAL"), eq(0))).willReturn(
                new RankingView(DAY, 1, 0, 50, List.of(other), me));
        mvc.perform(get("/api/progression/ranking").param("tier", "CONTINENTAL").param("page", "0").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").value("2026-12-20"))
                .andExpect(jsonPath("$.players").value(1))
                .andExpect(jsonPath("$.pageSize").value(50))
                .andExpect(jsonPath("$.entries[0].playerId").value(OTHER.toString()))
                .andExpect(jsonPath("$.entries[0].displayName").value("Rich Air"))
                .andExpect(jsonPath("$.entries[0].tier").value("CONTINENTAL"))
                .andExpect(jsonPath("$.me.position").value(2));
    }

    @Test
    void rankingWithoutParametersAndBeforeTheFirstSnapshot() throws Exception {
        given(ranking.ranking(eq(PLAYER), isNull(), isNull())).willReturn(new RankingView(null, 0, 0, 50, List.of(),
                null));
        mvc.perform(get("/api/progression/ranking").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").isEmpty())
                .andExpect(jsonPath("$.entries.length()").value(0))
                .andExpect(jsonPath("$.me").isEmpty());
    }

    @Test
    void rankingErrors() throws Exception {
        given(ranking.ranking(eq(PLAYER), eq("GOLD"), any())).willThrow(new InvalidTierException("no"));
        mvc.perform(get("/api/progression/ranking").param("tier", "GOLD").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("progression.invalid_tier"));
        given(ranking.ranking(eq(PLAYER), any(), eq(-1))).willThrow(new InvalidPageException("no"));
        mvc.perform(get("/api/progression/ranking").param("page", "-1").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("progression.invalid_page"));
        mvc.perform(get("/api/progression/ranking").param("page", "two").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("progression.invalid_page"));
    }

    @Test
    void characteristicPoints() throws Exception {
        given(points.characteristicPoints(PLAYER)).willReturn(pointsView());
        mvc.perform(get("/api/progression/characteristic-points").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unallocated").value(20))
                .andExpect(jsonPath("$.allocated.COMFORT").value(30))
                .andExpect(jsonPath("$.allocated.VALUE_FOR_MONEY").value(0))
                .andExpect(jsonPath("$.allocated.EXTRAS").value(0))
                .andExpect(jsonPath("$.allocated.SAFETY").doesNotExist())
                .andExpect(jsonPath("$.capPerCharacteristic").value(300))
                .andExpect(jsonPath("$.step").value(10));
    }

    @Test
    void allocateAnswersWithTheGetBody() throws Exception {
        given(points.characteristicPoints(PLAYER)).willReturn(pointsView());
        mvc.perform(post("/api/progression/characteristic-points").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"characteristic\":\"COMFORT\",\"points\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allocated.COMFORT").value(30));
        verify(allocate).allocate(PLAYER, "COMFORT", 30);
    }

    @Test
    void allocateErrors() throws Exception {
        String body = "{\"characteristic\":\"%s\",\"points\":%d}";
        willThrow(new PointsUnavailableException("no")).given(allocate).allocate(any(), eq("EXTRAS"), eq(990));
        willThrow(new CharacteristicCapException("no")).given(allocate).allocate(any(), eq("EXTRAS"), eq(310));
        willThrow(new InvalidPointsException("no")).given(allocate).allocate(any(), eq("EXTRAS"), eq(5));
        willThrow(new InvalidCharacteristicException("no")).given(allocate).allocate(any(), eq("SAFETY"), anyInt());
        Object[][] cases = {{"EXTRAS", 990, 409, "progression.points_unavailable"},
                {"EXTRAS", 310, 409, "progression.characteristic_cap"},
                {"EXTRAS", 5, 400, "progression.invalid_points"},
                {"SAFETY", 10, 400, "progression.invalid_characteristic"}};
        for (Object[] c : cases) {
            mvc.perform(post("/api/progression/characteristic-points").with(player())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body.formatted(c[0], c[1])))
                    .andExpect(status().is((int) c[2]))
                    .andExpect(jsonPath("$.code").value((String) c[3]));
        }
        mvc.perform(post("/api/progression/characteristic-points").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"characteristic\":\"EXTRAS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void aBusyDatabaseIs503() throws Exception {
        willThrow(new PessimisticLockingFailureException("lock timeout")).given(allocate)
                .allocate(any(), anyString(), anyInt());
        mvc.perform(post("/api/progression/characteristic-points").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"characteristic\":\"EXTRAS\",\"points\":10}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("system.busy"));
    }
}
