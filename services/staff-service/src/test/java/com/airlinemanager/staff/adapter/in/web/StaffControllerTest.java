package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.HireStaffUseCase;
import com.airlinemanager.staff.application.port.in.RetireStaffUseCase;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.config.SecurityConfig;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.HiringStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Wages;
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
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = StaffController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class StaffControllerTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final UUID REQUEST = UUID.fromString("11111111-2222-3333-4444-555555555555");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    @Autowired
    MockMvc mvc;

    @MockBean
    GetWorkforceQuery query;
    @MockBean
    HireStaffUseCase hire;
    @MockBean
    RetireStaffUseCase retire;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    static HiringRequest hiring(HiringStatus status) {
        return HiringRequest.restore(REQUEST, 10, 3_000, NOW, status, status == HiringStatus.PAYMENT_PENDING ? null : NOW,
                status == HiringStatus.HIRED ? 10 : 0, null, 0);
    }

    static WorkforceView view(Optional<HiringRequest> pending) {
        return new WorkforceView(37, 27, 10, 0, 27 * 120 + 10 * 60, Wages.defaults(), 25, 6, 6, pending);
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get("/api/staff")).andExpect(status().isUnauthorized());
        verifyNoInteractions(query);
    }

    @Test
    void staffInTheFrozenShape() throws Exception {
        given(query.workforce(PLAYER)).willReturn(view(Optional.of(hiring(HiringStatus.PAYMENT_PENDING))));
        mvc.perform(get("/api/staff").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobs").value(37))
                .andExpect(jsonPath("$.agencyWorkers").value(27))
                .andExpect(jsonPath("$.permanentWorkers").value(10))
                .andExpect(jsonPath("$.idleWorkers").value(0))
                .andExpect(jsonPath("$.dailyPayroll").value(3_840))
                .andExpect(jsonPath("$.wages.agencyPerDay").value(120))
                .andExpect(jsonPath("$.wages.permanentPerDay").value(60))
                .andExpect(jsonPath("$.wages.hiringCost").value(300))
                .andExpect(jsonPath("$.byAsset.hubs").value(25))
                .andExpect(jsonPath("$.byAsset.routes").value(6))
                .andExpect(jsonPath("$.byAsset.aircraft").value(6))
                .andExpect(jsonPath("$.pendingHiring.requestId").value(REQUEST.toString()))
                .andExpect(jsonPath("$.pendingHiring.workers").value(10))
                .andExpect(jsonPath("$.pendingHiring.cost").value(3_000));
    }

    @Test
    void beforeTheFirstAssetAllZerosAndNoPendingHiring() throws Exception {
        given(query.workforce(PLAYER)).willReturn(WorkforceView.empty(Wages.defaults()));
        mvc.perform(get("/api/staff").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobs").value(0))
                .andExpect(jsonPath("$.dailyPayroll").value(0))
                .andExpect(jsonPath("$.byAsset.hubs").value(0))
                .andExpect(jsonPath("$.pendingHiring").isEmpty());
    }

    @Test
    void hiringIsAccepted() throws Exception {
        given(hire.hire(PLAYER, 10)).willReturn(hiring(HiringStatus.PAYMENT_PENDING));
        mvc.perform(post("/api/staff/hiring").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workers\":10}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.requestId").value(REQUEST.toString()))
                .andExpect(jsonPath("$.workers").value(10))
                .andExpect(jsonPath("$.cost").value(3_000))
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"));
    }

    @Test
    void hiringErrors() throws Exception {
        given(hire.hire(PLAYER, 0)).willThrow(new InvalidWorkersException("x"));
        given(hire.hire(eq(PLAYER), isNull())).willThrow(new InvalidWorkersException("x"));
        given(hire.hire(PLAYER, 500)).willThrow(new NotEnoughAgencyWorkersException("x"));
        given(hire.hire(PLAYER, 5)).willThrow(new HiringPendingException("x"));
        String[][] cases = {{"{\"workers\":0}", "400", "staff.invalid_workers"},
                {"{}", "400", "staff.invalid_workers"},
                {"{\"workers\":500}", "409", "staff.not_enough_agency_workers"},
                {"{\"workers\":5}", "409", "staff.hiring_pending"}};
        for (String[] c : cases) {
            mvc.perform(post("/api/staff/hiring").with(player()).contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().is(Integer.parseInt(c[1])))
                    .andExpect(jsonPath("$.code").value(c[2]));
        }
    }

    @Test
    void aHiringByIdAndItsStatuses() throws Exception {
        for (HiringStatus s : HiringStatus.values()) {
            given(query.hiring(PLAYER, REQUEST)).willReturn(hiring(s));
            mvc.perform(get("/api/staff/hiring/" + REQUEST).with(player()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.requestId").value(REQUEST.toString()))
                    .andExpect(jsonPath("$.status").value(s.name()));
        }
    }

    @Test
    void unknownOrMalformedHiringIs404() throws Exception {
        UUID other = UUID.randomUUID();
        given(query.hiring(PLAYER, other)).willThrow(new HiringNotFoundException("x"));
        mvc.perform(get("/api/staff/hiring/" + other).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("staff.hiring_not_found"));
        mvc.perform(get("/api/staff/hiring/not-a-uuid").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("staff.hiring_not_found"));
    }

    @Test
    void retirementAnswersTheStaffBody() throws Exception {
        given(retire.retire(PLAYER, 2)).willReturn(view(Optional.empty()));
        mvc.perform(post("/api/staff/retirement").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workers\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobs").value(37))
                .andExpect(jsonPath("$.pendingHiring").isEmpty());
    }

    @Test
    void retirementErrors() throws Exception {
        given(retire.retire(PLAYER, 0)).willThrow(new InvalidWorkersException("x"));
        given(retire.retire(PLAYER, 3)).willThrow(new NotEnoughIdleWorkersException("x"));
        mvc.perform(post("/api/staff/retirement").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workers\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("staff.invalid_workers"));
        mvc.perform(post("/api/staff/retirement").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workers\":3}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("staff.not_enough_idle_workers"));
    }

    @Test
    void malformedBodyIs400() throws Exception {
        mvc.perform(post("/api/staff/hiring").with(player()).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void busyDatabaseIs503WithRetryAfter() throws Exception {
        given(query.workforce(any())).willThrow(new PessimisticLockingFailureException("lock timeout"));
        mvc.perform(get("/api/staff").with(player()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("system.busy"));
    }
}
