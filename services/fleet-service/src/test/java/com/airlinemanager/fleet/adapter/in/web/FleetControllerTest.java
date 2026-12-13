package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.AssignAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.CheckRequestedView;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.RequestCheckUseCase;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftCommand;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftUseCase;
import com.airlinemanager.fleet.config.SecurityConfig;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.AircraftWornOutException;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.exception.CheckNotNeededException;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.RunwayTooShortException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = FleetController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class FleetControllerTest {

    static final String PLAYER = "11111111-1111-1111-1111-111111111111";
    static final PlayerId PLAYER_ID = PlayerId.of(PLAYER);
    static final AircraftId AIRCRAFT_ID = AircraftId.of("22222222-2222-2222-2222-222222222222");
    static final RouteId ROUTE_ID = RouteId.of("33333333-3333-3333-3333-333333333333");
    static final Instant ORDERED = Instant.parse("2026-12-11T10:00:00Z");
    static final AircraftView PENDING = new AircraftView(AIRCRAFT_ID, "KS-40", "Kestrel 40", "AM-7Q2K",
            AircraftStatus.PENDING_PAYMENT, new CabinLayout(30, 6, 0), 0, 1, null, null, 1_200_000, ORDERED, null,
            null, null, List.of(), null, 0);
    /** 49 blocks of 204 minutes back to back: 9,996 of 10,080 minutes, 99.16 %. */
    static final List<Integer> WEEK = IntStream.range(0, 49).map(i -> i * 204).boxed().toList();
    static final AircraftView ASSIGNED = new AircraftView(AIRCRAFT_ID, "KS-40", "Kestrel 40", "AM-7Q2K",
            AircraftStatus.IN_SERVICE, new CabinLayout(30, 6, 0), 16, 2,
            new AircraftView.AssignmentView(ROUTE_ID, 49), CheckType.A, 1_200_000, ORDERED,
            ORDERED.plusSeconds(5), null, null, WEEK, 204L, 9_916);

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER));
    }

    @Autowired MockMvc mvc;
    @MockBean GetModelsQuery models;
    @MockBean OrderAircraftUseCase order;
    @MockBean ScheduleAircraftUseCase schedule;
    @MockBean GetFleetQuery fleet;
    @MockBean ConfigureCabinUseCase cabin;
    @MockBean AssignAircraftUseCase assign;
    @MockBean UnassignAircraftUseCase unassign;
    @MockBean RequestCheckUseCase checks;

    @Test
    void modelsWithoutRouteHaveNullFit() throws Exception {
        given(models.listModels(any())).willReturn(List.of(new ModelView(SMALL, null, null)));

        mvc.perform(get("/api/fleet/models").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].modelId").value("KS-40"))
                .andExpect(jsonPath("$[0].name").value("Kestrel 40"))
                .andExpect(jsonPath("$[0].maker").value(SMALL.maker()))
                .andExpect(jsonPath("$[0].rangeKm").value(1600))
                .andExpect(jsonPath("$[0].cruiseKmh").value(520))
                .andExpect(jsonPath("$[0].category").value(3))
                .andExpect(jsonPath("$[0].cabinUnits").value(48))
                .andExpect(jsonPath("$[0].maxBusiness").value(8))
                .andExpect(jsonPath("$[0].maxFirst").value(0))
                .andExpect(jsonPath("$[0].price").value(1_200_000))
                .andExpect(jsonPath("$[0].checkACost").value(18_000))
                .andExpect(jsonPath("$[0].checkDCost").value(120_000))
                .andExpect(jsonPath("$[0].fits").isEmpty())
                .andExpect(jsonPath("$[0].maxWeeklyRotations").isEmpty());
    }

    @Test
    void modelsForARoute() throws Exception {
        given(models.listModelsFor(PLAYER_ID, ROUTE_ID))
                .willReturn(List.of(new ModelView(SMALL, false, null), new ModelView(LONG, true, 11)));

        mvc.perform(get("/api/fleet/models").param("routeId", ROUTE_ID.toString()).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fits").value(false))
                .andExpect(jsonPath("$[1].fits").value(true))
                .andExpect(jsonPath("$[1].maxWeeklyRotations").value(11));
        mvc.perform(get("/api/fleet/models").param("routeId", "nope").with(player()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("fleet.route_not_active"));
    }

    @Test
    void orderIs202AndUsesOnlyTheTokensPlayer() throws Exception {
        given(order.order(new OrderAircraftCommand(PLAYER_ID, new AircraftModelId("KS-40"),
                new CabinLayout(30, 6, 0)))).willReturn(PENDING);

        mvc.perform(post("/api/fleet/aircraft").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modelId\":\"ks-40\",\"economy\":30,\"business\":6,\"first\":0,\"playerId\":\""
                                + UUID.randomUUID() + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.aircraftId").value(AIRCRAFT_ID.toString()))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.price").value(1_200_000));
    }

    /** {@code LONG} gated by its research, as fleet V7 seeds it. */
    static com.airlinemanager.fleet.domain.model.AircraftModel gated(com.airlinemanager.fleet.domain.model.AircraftModel m) {
        return new com.airlinemanager.fleet.domain.model.AircraftModel(m.id(), m.name(), m.maker(), m.rangeKm(),
                m.cruiseKmh(), m.category(), m.cabinUnits(), m.maxBusiness(), m.maxFirst(), m.price(), m.checkACost(),
                m.checkDCost(), "AIR-" + m.id().code());
    }

    @Test
    void modelsCarryLockedAndUnlockResearchId() throws Exception {
        given(models.listModels(any())).willReturn(List.of(new ModelView(SMALL, null, null),
                new ModelView(gated(LONG), null, null, true)));

        mvc.perform(get("/api/fleet/models").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].locked").value(false))
                .andExpect(jsonPath("$[0].unlockResearchId").isEmpty())
                .andExpect(jsonPath("$[1].modelId").value("NS-260"))
                .andExpect(jsonPath("$[1].locked").value(true))
                .andExpect(jsonPath("$[1].unlockResearchId").value("AIR-NS-260"));
    }

    @Test
    void orderingALockedModelIs409WithTheResearchNeeded() throws Exception {
        given(order.order(any())).willThrow(
                new com.airlinemanager.fleet.domain.exception.ModelLockedException("NS-260", "AIR-NS-260"));

        mvc.perform(post("/api/fleet/aircraft").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modelId\":\"NS-260\",\"economy\":200,\"business\":20,\"first\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("fleet.model_locked"))
                .andExpect(jsonPath("$.unlockResearchId").value("AIR-NS-260"));
    }

    @Test
    void badOrdersAre400Or404() throws Exception {
        mvc.perform(post("/api/fleet/aircraft").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modelId\":\"KS-40\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(post("/api/fleet/aircraft").with(player()).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(post("/api/fleet/aircraft").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modelId\":\"KS-40\",\"economy\":-1,\"business\":0,\"first\":0}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("fleet.invalid_cabin"));
        mvc.perform(post("/api/fleet/aircraft").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modelId\":\"jumbo\",\"economy\":1,\"business\":0,\"first\":0}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.model_not_found"));
        verifyNoInteractions(order);
    }

    @Test
    void aircraftHasTheContractShape() throws Exception {
        given(fleet.listAircraft(PLAYER_ID)).willReturn(List.of(ASSIGNED, PENDING));

        mvc.perform(get("/api/fleet/aircraft").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].aircraftId").value(AIRCRAFT_ID.toString()))
                .andExpect(jsonPath("$[0].modelId").value("KS-40"))
                .andExpect(jsonPath("$[0].modelName").value("Kestrel 40"))
                .andExpect(jsonPath("$[0].registration").value("AM-7Q2K"))
                .andExpect(jsonPath("$[0].status").value("IN_SERVICE"))
                .andExpect(jsonPath("$[0].economy").value(30))
                .andExpect(jsonPath("$[0].business").value(6))
                .andExpect(jsonPath("$[0].first").value(0))
                .andExpect(jsonPath("$[0].wearPercent").value(16))
                .andExpect(jsonPath("$[0].ageBand").value(2))
                .andExpect(jsonPath("$[0].assignment.routeId").value(ROUTE_ID.toString()))
                .andExpect(jsonPath("$[0].assignment.weeklyRotations").value(49))
                .andExpect(jsonPath("$[0].pendingCheck").value("A"))
                .andExpect(jsonPath("$[0].price").value(1_200_000))
                .andExpect(jsonPath("$[0].orderedAt").value("2026-12-11T10:00:00Z"))
                .andExpect(jsonPath("$[0].deliveredAt").value("2026-12-11T10:00:05Z"))
                .andExpect(jsonPath("$[0].cancelReason").isEmpty())
                .andExpect(jsonPath("$[0].departures.length()").value(49))
                .andExpect(jsonPath("$[0].departures[1]").value(204))
                .andExpect(jsonPath("$[0].roundTripMinutes").value(204))
                .andExpect(jsonPath("$[0].utilisation").value(0.9916))
                .andExpect(jsonPath("$[1].departures.length()").value(0))
                .andExpect(jsonPath("$[1].roundTripMinutes").isEmpty())
                .andExpect(jsonPath("$[1].utilisation").value(0))
                .andExpect(jsonPath("$[1].assignment").isEmpty())
                .andExpect(jsonPath("$[1].pendingCheck").isEmpty())
                .andExpect(jsonPath("$[1].deliveredAt").isEmpty());
    }

    @Test
    void unknownOrMalformedAircraftIs404() throws Exception {
        given(fleet.getAircraft(any(), any())).willThrow(new AircraftNotFoundException("not found"));
        mvc.perform(get("/api/fleet/aircraft/" + AIRCRAFT_ID).with(player()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.aircraft_not_found"));
        mvc.perform(delete("/api/fleet/aircraft/not-a-uuid/assignment").with(player()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.aircraft_not_found"));
        verifyNoInteractions(unassign);
    }

    @Test
    void cabinAssignmentAndUnassign() throws Exception {
        given(cabin.configureCabin(PLAYER_ID, AIRCRAFT_ID, new CabinLayout(48, 0, 0))).willReturn(PENDING);
        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/cabin").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"economy\":48,\"business\":0,\"first\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.aircraftId").value(AIRCRAFT_ID.toString()));

        given(assign.assign(new AssignAircraftCommand(PLAYER_ID, AIRCRAFT_ID, ROUTE_ID, 49))).willReturn(ASSIGNED);
        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/assignment").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"routeId\":\"" + ROUTE_ID + "\",\"weeklyRotations\":49}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assignment.weeklyRotations").value(49));
        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/assignment").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"routeId\":\"" + ROUTE_ID + "\",\"weeklyRotations\":0}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));

        mvc.perform(delete("/api/fleet/aircraft/" + AIRCRAFT_ID + "/assignment").with(player()))
                .andExpect(status().isNoContent());
        verify(unassign).unassign(PLAYER_ID, AIRCRAFT_ID);
    }

    @Test
    void scheduleReplacesTheWeek() throws Exception {
        given(schedule.schedule(new ScheduleAircraftCommand(PLAYER_ID, AIRCRAFT_ID, ROUTE_ID, List.of(9000, 0))))
                .willReturn(ASSIGNED);
        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/schedule").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"routeId\":\"" + ROUTE_ID + "\",\"departures\":[9000,0]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.routeId").value(ROUTE_ID.toString()))
                .andExpect(jsonPath("$.departures[0]").value(0))
                .andExpect(jsonPath("$.utilisation").value(0.9916));

        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/schedule").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"routeId\":\"" + ROUTE_ID + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(put("/api/fleet/aircraft/not-a-uuid/schedule").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"routeId\":\"" + ROUTE_ID + "\",\"departures\":[0]}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.aircraft_not_found"));
    }

    @Test
    void scheduleErrorsMapToProblemDetailCodes() throws Exception {
        expectScheduleError(new InvalidScheduleException("x"), 400, "fleet.invalid_schedule");
        expectScheduleError(new ScheduleOverlapException("x"), 409, "fleet.schedule_overlap");
        expectScheduleError(new WeeklyHoursExceededException("x"), 409, "fleet.weekly_hours_exceeded");
        expectScheduleError(new RouteNotActiveException("x"), 409, "fleet.route_not_active");
    }

    void expectScheduleError(RuntimeException error, int status, String code) throws Exception {
        willThrow(error).given(schedule).schedule(any());
        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/schedule").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"routeId\":\"" + ROUTE_ID + "\",\"departures\":[0]}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void assignmentErrorsMapToProblemDetailCodes() throws Exception {
        expectAssignError(new OutOfRangeException("x"), 409, "fleet.out_of_range");
        expectAssignError(new RunwayTooShortException("x"), 409, "fleet.runway_too_short");
        expectAssignError(new WeeklyHoursExceededException("x"), 409, "fleet.weekly_hours_exceeded");
        expectAssignError(new RouteNotActiveException("x"), 409, "fleet.route_not_active");
        expectAssignError(new AircraftNotInServiceException("x"), 409, "fleet.aircraft_not_in_service");
        expectAssignError(new AircraftWornOutException("x"), 409, "fleet.aircraft_worn_out");
        expectAssignError(new AircraftAssignedException("x"), 409, "fleet.aircraft_assigned");
        expectAssignError(new InvalidCabinException("x"), 400, "fleet.invalid_cabin");
        expectAssignError(new ModelNotFoundException("x"), 404, "fleet.model_not_found");
        expectAssignError(new AirportsUnavailableException("x"), 503, "fleet.airports_unavailable");
    }

    void expectAssignError(RuntimeException error, int status, String code) throws Exception {
        willThrow(error).given(assign).assign(any());
        mvc.perform(put("/api/fleet/aircraft/" + AIRCRAFT_ID + "/assignment").with(player())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"routeId\":\"" + ROUTE_ID + "\",\"weeklyRotations\":1}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void checksAre202OrConflicts() throws Exception {
        given(checks.requestCheck(PLAYER_ID, AIRCRAFT_ID, CheckType.D))
                .willReturn(new CheckRequestedView(AIRCRAFT_ID, CheckType.D, 120_000));
        mvc.perform(post("/api/fleet/aircraft/" + AIRCRAFT_ID + "/checks").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"D\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.aircraftId").value(AIRCRAFT_ID.toString()))
                .andExpect(jsonPath("$.check").value("D"))
                .andExpect(jsonPath("$.cost").value(120_000));

        mvc.perform(post("/api/fleet/aircraft/" + AIRCRAFT_ID + "/checks").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"C\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));

        willThrow(new PaymentPendingException("x")).given(checks).requestCheck(any(), any(), any());
        mvc.perform(post("/api/fleet/aircraft/" + AIRCRAFT_ID + "/checks").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"A\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("fleet.payment_pending"));
        willThrow(new CheckNotNeededException("x")).given(checks).requestCheck(any(), any(), any());
        mvc.perform(post("/api/fleet/aircraft/" + AIRCRAFT_ID + "/checks").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"A\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("fleet.check_not_needed"));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/fleet/aircraft")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/fleet/models")).andExpect(status().isUnauthorized());
        verifyNoInteractions(fleet, models);
    }
}
