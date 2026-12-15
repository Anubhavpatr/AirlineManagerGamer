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
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.airlinemanager.staff.domain.model.TrainingCosts;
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
    @MockBean
    com.airlinemanager.staff.application.port.in.TrainStaffUseCase train;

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
                .andExpect(jsonPath("$.pendingHiring.cost").value(3_000))
                .andExpect(jsonPath("$.perks.hiringDiscountPercent").value(0))
                .andExpect(jsonPath("$.perks.trainingDiscountPercent").value(0))
                .andExpect(jsonPath("$.perks.managerCoverBonus").value(0))
                .andExpect(jsonPath("$.managers.coverPerManager").value(40));
    }

    /** Round 13 (U-e): the perks and the effective values they give. */
    @Test
    void researchPerksAndTheEffectiveCosts() throws Exception {
        ResearchPerks perks = new ResearchPerks(20, 25, 10);
        given(query.workforce(PLAYER)).willReturn(WorkforceView.empty(perks.applyTo(Wages.defaults()),
                perks.applyTo(TrainingCosts.defaults()), perks));
        mvc.perform(get("/api/staff").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.perks.hiringDiscountPercent").value(20))
                .andExpect(jsonPath("$.perks.trainingDiscountPercent").value(25))
                .andExpect(jsonPath("$.perks.managerCoverBonus").value(10))
                .andExpect(jsonPath("$.wages.hiringCost").value(240))
                .andExpect(jsonPath("$.wages.trainingCost.ENTRY").value(300))
                .andExpect(jsonPath("$.wages.trainingCost.MANAGER").value(1_875))
                .andExpect(jsonPath("$.managers.coverPerManager").value(50));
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

    // --- round 12 (brief T-g): training, levels and managers -------------------------------------------------

    static com.airlinemanager.staff.domain.model.TrainingRequest training(
            com.airlinemanager.staff.domain.model.TrainingStatus status, int trained) {
        return com.airlinemanager.staff.domain.model.TrainingRequest.restore(REQUEST,
                com.airlinemanager.staff.domain.model.TrainingArea.GROUND,
                com.airlinemanager.staff.domain.model.TrainingStep.ENTRY, 10, 4_000, NOW, status,
                status == com.airlinemanager.staff.domain.model.TrainingStatus.PAYMENT_PENDING ? null : NOW, trained,
                null, 0);
    }

    @Test
    void trainingIsAcceptedWithANullTrained() throws Exception {
        given(train.train(PLAYER, "GROUND", "ENTRY", 10)).willReturn(training(
                com.airlinemanager.staff.domain.model.TrainingStatus.PAYMENT_PENDING, 0));
        mvc.perform(post("/api/staff/training").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"area\":\"GROUND\",\"step\":\"ENTRY\",\"workers\":10}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.requestId").value(REQUEST.toString()))
                .andExpect(jsonPath("$.area").value("GROUND"))
                .andExpect(jsonPath("$.step").value("ENTRY"))
                .andExpect(jsonPath("$.workers").value(10))
                .andExpect(jsonPath("$.cost").value(4_000))
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.trained").isEmpty())
                .andExpect(jsonPath("$.trained").hasJsonPath());
    }

    @Test
    void aTrainedRequestShowsTheWorkersTrained() throws Exception {
        given(query.training(PLAYER, REQUEST)).willReturn(training(
                com.airlinemanager.staff.domain.model.TrainingStatus.TRAINED, 7));
        mvc.perform(get("/api/staff/training/" + REQUEST).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TRAINED"))
                .andExpect(jsonPath("$.trained").value(7));
    }

    @Test
    void trainingErrors() throws Exception {
        String body = "{\"area\":\"%s\",\"step\":\"%s\",\"workers\":%d}";
        given(train.train(PLAYER, "MOON", "ENTRY", 1)).willThrow(
                new com.airlinemanager.staff.domain.exception.InvalidAreaException("x"));
        given(train.train(PLAYER, "GROUND", "CAPTAIN", 1)).willThrow(
                new com.airlinemanager.staff.domain.exception.InvalidTrainingStepException("x"));
        given(train.train(PLAYER, "GROUND", "ENTRY", 0)).willThrow(new InvalidWorkersException("x"));
        given(train.train(PLAYER, "GROUND", "ENTRY", 999)).willThrow(
                new com.airlinemanager.staff.domain.exception.NotEnoughTrainableWorkersException("x"));
        given(train.train(PLAYER, "GROUND", "ENTRY", 2)).willThrow(
                new com.airlinemanager.staff.domain.exception.TrainingPendingException("x"));
        Object[][] cases = {
                {"MOON", "ENTRY", 1, 400, "staff.invalid_area"},
                {"GROUND", "CAPTAIN", 1, 400, "staff.invalid_training_step"},
                {"GROUND", "ENTRY", 0, 400, "staff.invalid_workers"},
                {"GROUND", "ENTRY", 999, 409, "staff.not_enough_trainable_workers"},
                {"GROUND", "ENTRY", 2, 409, "staff.training_pending"}};
        for (Object[] c : cases) {
            mvc.perform(post("/api/staff/training").with(player()).contentType(MediaType.APPLICATION_JSON)
                            .content(body.formatted(c[0], c[1], c[2])))
                    .andExpect(status().is((int) c[3]))
                    .andExpect(jsonPath("$.code").value(c[4]));
        }
        mvc.perform(get("/api/staff/training/not-a-uuid").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("staff.training_not_found"));
        given(query.training(PLAYER, REQUEST)).willThrow(
                new com.airlinemanager.staff.domain.exception.TrainingNotFoundException("x"));
        mvc.perform(get("/api/staff/training/" + REQUEST).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("staff.training_not_found"));
    }

    @Test
    void staffShowsLevelsTrainingAndManagers() throws Exception {
        var levels = new com.airlinemanager.staff.domain.model.StaffLevels(0,
                java.util.Map.of(com.airlinemanager.staff.domain.model.TrainingArea.GROUND, 7),
                java.util.Map.of(com.airlinemanager.staff.domain.model.TrainingArea.GROUND, 2), 1);
        var w = com.airlinemanager.staff.domain.model.Workforce.restore(PLAYER, 25, 6, 6, levels, Wages.defaults(),
                Wages.defaults().dailyPayroll(27, levels), java.util.List.of(),
                java.util.List.of(training(com.airlinemanager.staff.domain.model.TrainingStatus.PAYMENT_PENDING, 0)));
        given(query.workforce(PLAYER)).willReturn(WorkforceView.of(w, Wages.defaults(),
                com.airlinemanager.staff.domain.model.TrainingCosts.defaults()));
        mvc.perform(get("/api/staff").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permanentWorkers").value(10))
                .andExpect(jsonPath("$.levels.recruits").value(0))
                .andExpect(jsonPath("$.levels.entry.GROUND").value(7))
                .andExpect(jsonPath("$.levels.entry.TECHNICAL").value(0))
                .andExpect(jsonPath("$.levels.professional.GROUND").value(2))
                .andExpect(jsonPath("$.levels.managers").value(1))
                .andExpect(jsonPath("$.training.areas.length()").value(4))
                .andExpect(jsonPath("$.training.areas[0].area").value("GROUND"))
                .andExpect(jsonPath("$.training.areas[0].characteristics[0]").value("RELIABILITY"))
                .andExpect(jsonPath("$.training.areas[0].characteristics[2]").value("VALUE_FOR_MONEY"))
                .andExpect(jsonPath("$.training.areas[0].entry").value(7))
                .andExpect(jsonPath("$.training.areas[0].professional").value(2))
                .andExpect(jsonPath("$.training.areas[0].gauges.length()").value(3))
                .andExpect(jsonPath("$.training.areas[0].gauges[0].characteristic").value("RELIABILITY"))
                .andExpect(jsonPath("$.training.areas[0].gauges[0].units").value(9))
                .andExpect(jsonPath("$.training.areas[0].gauges[0].size").value(40))
                .andExpect(jsonPath("$.training.areas[0].gauges[0].points").value(0))
                .andExpect(jsonPath("$.training.areas[0].gauges[2].units").value(1))
                .andExpect(jsonPath("$.training.areas[3].area").value("TECHNICAL"))
                .andExpect(jsonPath("$.training.points.SAFETY").value(0))
                .andExpect(jsonPath("$.training.points.length()").value(6))
                .andExpect(jsonPath("$.training.pending.requestId").value(REQUEST.toString()))
                .andExpect(jsonPath("$.training.pending.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.managers.managers").value(1))
                .andExpect(jsonPath("$.managers.coverPerManager").value(40))
                .andExpect(jsonPath("$.managers.covered").value(9))
                .andExpect(jsonPath("$.managers.savingPerDay").value(54))
                .andExpect(jsonPath("$.managers.overRatio").value(false))
                .andExpect(jsonPath("$.managers.surchargePerDay").value(0))
                .andExpect(jsonPath("$.wages.entryPerDay").value(70))
                .andExpect(jsonPath("$.wages.professionalPerDay").value(85))
                .andExpect(jsonPath("$.wages.managerPerDay").value(160))
                .andExpect(jsonPath("$.wages.trainingCost.ENTRY").value(400))
                .andExpect(jsonPath("$.wages.trainingCost.PROFESSIONAL").value(900))
                .andExpect(jsonPath("$.wages.trainingCost.MANAGER").value(2_500));
    }

    @Test
    void beforeTheFirstAssetTheTrainingBlockHasNoPendingTraining() throws Exception {
        given(query.workforce(PLAYER)).willReturn(WorkforceView.empty(Wages.defaults()));
        mvc.perform(get("/api/staff").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.training.pending").isEmpty())
                .andExpect(jsonPath("$.training.areas.length()").value(4))
                .andExpect(jsonPath("$.managers.managers").value(0))
                .andExpect(jsonPath("$.managers.overRatio").value(false));
    }
}
