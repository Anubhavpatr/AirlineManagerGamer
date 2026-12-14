package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeFleetQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeHubsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeOperationsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeRoutesQuery;
import com.airlinemanager.homeview.config.SecurityConfig;
import com.airlinemanager.homeview.domain.exception.HomeDashboardNotReadyException;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.GameTime;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.PlayerSection;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.WalletSection;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = HomeController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class HomeControllerTest {

    static final PlayerId ID = new PlayerId(UUID.fromString("01a26388-4576-79b3-8de1-ae34a18ef963"));
    static final Instant T = Instant.parse("2026-12-11T04:14:51Z");

    @Autowired MockMvc mvc;
    @MockBean GetHomeDashboardQuery getDashboard;
    @MockBean GetGameTimeQuery getGameTime;
    @MockBean GetHomeRoutesQuery getRoutes;
    @MockBean GetHomeFleetQuery getFleet;
    @MockBean GetHomeHubsQuery getHubs;
    @MockBean GetHomeOperationsQuery getOperations;
    @MockBean com.airlinemanager.homeview.application.port.in.GetHomeStandingQuery getStanding;

    @Test
    void returnsTheV1ContractWithPlaceholdersForSectionsWithoutASource() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 3), T,
                new WalletSection(51_003_523, 1, 2_800, 26_200_000), T, T));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.player.id").value(ID.toString()))
                .andExpect(jsonPath("$.player.displayName").value("pilot1"))
                .andExpect(jsonPath("$.player.rank").value(3))
                .andExpect(jsonPath("$.wallet.cash").value(51_003_523))
                .andExpect(jsonPath("$.wallet.researchPoints").value(26_200_000))
                .andExpect(jsonPath("$.airline").isEmpty())
                .andExpect(jsonPath("$.gameTime").isEmpty())
                .andExpect(jsonPath("$.routes").isArray())
                .andExpect(jsonPath("$.routes").isEmpty())
                .andExpect(jsonPath("$.fleet").isEmpty())
                .andExpect(jsonPath("$.hubs").isArray())
                .andExpect(jsonPath("$.hubs").isEmpty())
                .andExpect(jsonPath("$.operations").isEmpty()) // additive, ADR 0023: null before the first result
                .andExpect(jsonPath("$.badges.tasks").value(0))
                .andExpect(jsonPath("$.badges.stock").value(0));
    }

    @Test
    void gameTimeIsFilledOnceTheWorldIsKnownInWholeSeconds() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 3), T, null, null, T));
        given(getGameTime.getGameTime()).willReturn(Optional.of(
                new GameTime(Instant.parse("2066-09-12T05:26:00.999Z"), 60)));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameTime.now").value("2066-09-12T05:26:00Z"))
                .andExpect(jsonPath("$.gameTime.speed").value(60));
    }

    @Test
    void sectionWithoutItsFirstEventIsNull() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.player.displayName").value("pilot1"))
                .andExpect(jsonPath("$.wallet").isEmpty());
    }

    @Test
    void routesAreTheJwtPlayersOpenRoutes() throws Exception {
        RouteId routeId = new RouteId(UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11"));
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        given(getRoutes.getRoutes(ID)).willReturn(List.of(new HomeRoute(routeId, ID, new Iata("DXB"), new Iata("LHR"),
                new Coordinates(25.2532, 55.3657), new Coordinates(51.47, -0.4543))));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routes.length()").value(1))
                .andExpect(jsonPath("$.routes[0].id").value(routeId.toString()))
                .andExpect(jsonPath("$.routes[0].from").value("DXB"))
                .andExpect(jsonPath("$.routes[0].to").value("LHR"))
                .andExpect(jsonPath("$.routes[0].fromLat").value(25.2532))
                .andExpect(jsonPath("$.routes[0].fromLon").value(55.3657))
                .andExpect(jsonPath("$.routes[0].toLat").value(51.47))
                .andExpect(jsonPath("$.routes[0].toLon").value(-0.4543))
                .andExpect(jsonPath("$.routes[0].playerId").doesNotExist())
                .andExpect(jsonPath("$.routes[0].distanceKm").doesNotExist());
    }

    @Test
    void fleetShowsTheJwtPlayersCounters() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        given(getFleet.getFleet(ID)).willReturn(Optional.of(HomeFleet.restore(ID, 3, 1, 2, T)));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fleet.aircraft").value(3))
                .andExpect(jsonPath("$.fleet.unassigned").value(1))
                .andExpect(jsonPath("$.fleet.onOrder").value(2)) // additive, ADR 0020
                .andExpect(jsonPath("$.fleet.length()").value(3))
                .andExpect(jsonPath("$.player.displayName").value("pilot1"))
                .andExpect(jsonPath("$.routes").isArray());
    }

    /** ADR 0023: the additive daily result block. */
    @Test
    void operationsShowTheLatestSettledDay() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        given(getOperations.getOperations(ID)).willReturn(Optional.of(HomeOperations.restore(ID,
                LocalDate.parse("2066-09-11"), 120_500L, 98_250L, 22_250, false, T)));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operations.length()").value(6))
                .andExpect(jsonPath("$.operations.gameDay").value("2066-09-11"))
                .andExpect(jsonPath("$.operations.revenue").value(120_500))
                .andExpect(jsonPath("$.operations.costs").value(98_250))
                .andExpect(jsonPath("$.operations.profit").value(22_250))
                .andExpect(jsonPath("$.operations.unpaid").value(false));
    }

    @Test
    void round9StandingAndTheSevenDayStrip() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        LocalDate day = LocalDate.parse("2066-09-12");
        given(getOperations.getOperations(ID)).willReturn(Optional.of(HomeOperations.restore(ID, day, 1_000L, 4_000L,
                -3_000, true, T, java.util.List.of(
                        new com.airlinemanager.homeview.domain.model.ResultDayEntry(day.minusDays(1), 16_800, null, T),
                        new com.airlinemanager.homeview.domain.model.ResultDayEntry(day, -3_000, -4_815L, T)))));
        given(getStanding.getStanding(ID)).willReturn(Optional.of(
                com.airlinemanager.homeview.domain.model.HomeStanding.restore(ID, 2, "REGIONAL", 20_000, day, T, 3, 12,
                        day, T, java.util.List.of(
                                new com.airlinemanager.homeview.domain.model.HomeStanding.RankPosition(day, 3, T)))));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operations.revenue").value(1_000))
                .andExpect(jsonPath("$.operations.costs").value(4_000))
                .andExpect(jsonPath("$.operations.lastSevenDays.length()").value(2))
                .andExpect(jsonPath("$.operations.lastSevenDays[0].gameDay").value("2066-09-11"))
                .andExpect(jsonPath("$.operations.lastSevenDays[0].structuralProfit").isEmpty())
                .andExpect(jsonPath("$.operations.lastSevenDays[1].structuralProfit").value(-4_815))
                .andExpect(jsonPath("$.standing.stars").value(2))
                .andExpect(jsonPath("$.standing.tier").value("REGIONAL"))
                .andExpect(jsonPath("$.standing.sevenDayAverage").value(20_000))
                .andExpect(jsonPath("$.standing.gameDay").value("2066-09-12"))
                .andExpect(jsonPath("$.standing.position").value(3))
                .andExpect(jsonPath("$.standing.players").value(12))
                .andExpect(jsonPath("$.standing.positions[0].position").value(3));
    }

    @Test
    void standingIsNullUntilTheFirstProgressionEvent() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.standing").isEmpty());
    }

    @Test
    void anUnpaidDayShowsTheOwedLossWithoutRevenueAndCosts() throws Exception {
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        given(getOperations.getOperations(ID)).willReturn(Optional.of(HomeOperations.restore(ID,
                LocalDate.parse("2066-09-12"), null, null, -4_100, true, T)));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operations.gameDay").value("2066-09-12"))
                .andExpect(jsonPath("$.operations.revenue").isEmpty())
                .andExpect(jsonPath("$.operations.costs").isEmpty())
                .andExpect(jsonPath("$.operations.profit").value(-4_100))
                .andExpect(jsonPath("$.operations.unpaid").value(true));
    }

    @Test
    void hubsAreTheJwtPlayersHubsInOrder() throws Exception {
        HubId first = new HubId(UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e22"));
        HubId second = new HubId(UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e33"));
        given(getDashboard.getDashboard(ID)).willReturn(HomeDashboard.restore(ID,
                new PlayerSection("pilot1", null, 1), T, null, null, T));
        given(getHubs.getHubs(ID)).willReturn(List.of(
                new HomeHub(first, ID, new Iata("DXB"), new Coordinates(25.2528, 55.3644)),
                new HomeHub(second, ID, new Iata("LHR"), new Coordinates(51.47, -0.4543))));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hubs.length()").value(2))
                .andExpect(jsonPath("$.hubs[0].hubId").value(first.toString()))
                .andExpect(jsonPath("$.hubs[0].iata").value("DXB"))
                .andExpect(jsonPath("$.hubs[0].latitude").value(25.2528))
                .andExpect(jsonPath("$.hubs[0].longitude").value(55.3644))
                .andExpect(jsonPath("$.hubs[0].length()").value(4))
                .andExpect(jsonPath("$.hubs[1].iata").value("LHR"))
                .andExpect(jsonPath("$.airline").isEmpty())
                .andExpect(jsonPath("$.routes").isArray())
                .andExpect(jsonPath("$.player.displayName").value("pilot1"));
    }

    @Test
    void notReadyIs404ProblemWithCode() throws Exception {
        given(getDashboard.getDashboard(ID)).willThrow(new HomeDashboardNotReadyException(ID));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("home.not_ready"));
        verifyNoInteractions(getRoutes, getFleet, getHubs);
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/home/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getDashboard, getGameTime, getRoutes, getFleet, getHubs);
    }
}
