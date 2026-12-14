package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.application.port.in.GetLabQuery;
import com.airlinemanager.research.application.port.in.GetResearchQuery;
import com.airlinemanager.research.application.port.in.ItemView;
import com.airlinemanager.research.application.port.in.LabView;
import com.airlinemanager.research.application.port.in.RequestLabConversionUseCase;
import com.airlinemanager.research.application.port.in.ResearchOverview;
import com.airlinemanager.research.application.port.in.StartResearchUseCase;
import com.airlinemanager.research.config.SecurityConfig;
import com.airlinemanager.research.domain.Fixtures;
import com.airlinemanager.research.domain.exception.LabAmountOutOfRangeException;
import com.airlinemanager.research.domain.exception.LabConversionNotFoundException;
import com.airlinemanager.research.domain.exception.LabLimitException;
import com.airlinemanager.research.domain.exception.ResearchAlreadyDoneException;
import com.airlinemanager.research.domain.exception.ResearchBusyException;
import com.airlinemanager.research.domain.exception.ResearchLockedException;
import com.airlinemanager.research.domain.exception.ResearchNotFoundException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.ItemStatus;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabLimits;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchTotals;
import com.airlinemanager.research.domain.model.StartOutcome;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The frozen HTTP contract of brief section A: paths, status codes, error codes, JSON field names. */
@WebMvcTest(value = ResearchController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class ResearchControllerTest {

    static final PlayerId PLAYER = Fixtures.PLAYER;
    static final Instant NOW = Fixtures.NOW;

    @Autowired
    MockMvc mvc;

    @MockBean
    GetResearchQuery getResearch;
    @MockBean
    StartResearchUseCase startResearch;
    @MockBean
    GetLabQuery getLab;
    @MockBean
    RequestLabConversionUseCase convert;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    static ResearchItem item(String id) {
        return Fixtures.allItems().stream().filter(i -> i.id().value().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void withoutATokenEveryPathIsUnauthorized() throws Exception {
        mvc.perform(get("/api/research")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/research/GEN-LAB-1/start")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/research/lab")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getResearch, startResearch, getLab, convert);
    }

    @Test
    void overviewHasTheFrozenShape() throws Exception {
        ItemView running = new ItemView(item("GEN-LAB-1"), ItemStatus.IN_PROGRESS, Duration.ofMinutes(5), NOW,
                NOW.plusSeconds(300));
        ItemView locked = new ItemView(item("AIR-NS-260"), ItemStatus.LOCKED, Duration.ofMinutes(60), null, null);
        given(getResearch.overview(PLAYER)).willReturn(new ResearchOverview(1, 300_000, running,
                new ResearchTotals(1, 10, 15, true, 50), List.of(running, locked)));

        mvc.perform(get("/api/research").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.labLevel").value(1))
                .andExpect(jsonPath("$.dailyBudget").value(300_000))
                .andExpect(jsonPath("$.active.researchId").value("GEN-LAB-1"))
                .andExpect(jsonPath("$.active.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.active.completesAt").value(NOW.plusSeconds(300).toString()))
                .andExpect(jsonPath("$.totals.auditDiscountPercent").value(10))
                .andExpect(jsonPath("$.totals.simulationDiscountPercent").value(15))
                .andExpect(jsonPath("$.totals.cargoUnlocked").value(true))
                .andExpect(jsonPath("$.items[1].researchId").value("AIR-NS-260"))
                .andExpect(jsonPath("$.items[1].track").value("AIRCRAFT"))
                .andExpect(jsonPath("$.items[1].level").value(2))
                .andExpect(jsonPath("$.items[1].cost").value(2_375_000))
                .andExpect(jsonPath("$.items[1].durationSeconds").value(3600))
                .andExpect(jsonPath("$.items[1].prerequisites[0]").value("AIR-NS-230"))
                .andExpect(jsonPath("$.items[1].status").value("LOCKED"))
                .andExpect(jsonPath("$.items[1].effects[0].kind").value("AIRCRAFT_UNLOCK"))
                .andExpect(jsonPath("$.items[1].effects[0].ref").value("NS-260"));
    }

    @Test
    void overviewListsTheServicesTrackAndThePurchaseCap() throws Exception {
        ItemView service = new ItemView(item("SRV-LOUNGES-PREMIUM"), ItemStatus.AVAILABLE, Duration.ofMinutes(10), null,
                null);
        ItemView fleet = new ItemView(item("GEN-FLEET-1"), ItemStatus.DONE, Duration.ofMinutes(15), NOW, NOW);
        given(getResearch.overview(PLAYER)).willReturn(new ResearchOverview(1, 300_000, null,
                new ResearchTotals(1, 10, 15, true, 50, 800), List.of(service, fleet)));

        mvc.perform(get("/api/research").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.purchaseDiscountCapBp").value(800))
                .andExpect(jsonPath("$.items[0].researchId").value("SRV-LOUNGES-PREMIUM"))
                .andExpect(jsonPath("$.items[0].track").value("SERVICES"))
                .andExpect(jsonPath("$.items[0].kind").value("SERVICE"))
                .andExpect(jsonPath("$.items[0].requiresGeneral.level").value(1))
                .andExpect(jsonPath("$.items[0].requiresGeneral.count").value(2))
                .andExpect(jsonPath("$.items[0].effects[0].kind").value("SERVICE_UNLOCK"))
                .andExpect(jsonPath("$.items[0].effects[0].ref").value("LOUNGES:PREMIUM"))
                .andExpect(jsonPath("$.items[1].kind").value("FLEET"))
                .andExpect(jsonPath("$.items[1].track").value("GENERAL"))
                .andExpect(jsonPath("$.items[1].effects[0].kind").value("PURCHASE_DISCOUNT_CAP_BP"))
                .andExpect(jsonPath("$.items[1].effects[0].value").value(800));
    }

    @Test
    void overviewWithoutAnActiveResearchHasActiveNull() throws Exception {
        given(getResearch.overview(PLAYER)).willReturn(new ResearchOverview(0, 200_000, null, ResearchTotals.NONE,
                List.of()));
        mvc.perform(get("/api/research").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").isEmpty());
    }

    @Test
    void oneItemHasStartedAtAndCompletesAt() throws Exception {
        given(getResearch.item(PLAYER, ResearchId.of("GEN-LAB-1"))).willReturn(new ItemView(item("GEN-LAB-1"),
                ItemStatus.IN_PROGRESS, Duration.ofMinutes(5), NOW, NOW.plusSeconds(300)));
        mvc.perform(get("/api/research/GEN-LAB-1").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.researchId").value("GEN-LAB-1"))
                .andExpect(jsonPath("$.startedAt").value(NOW.toString()))
                .andExpect(jsonPath("$.completesAt").value(NOW.plusSeconds(300).toString()));
    }

    @Test
    void unknownOrMalformedResearchIsNotFound() throws Exception {
        given(getResearch.item(eq(PLAYER), any())).willThrow(new ResearchNotFoundException("GEN-NOPE-1"));
        mvc.perform(get("/api/research/GEN-NOPE-1").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("research.not_found"));
        mvc.perform(get("/api/research/" + "x".repeat(60)).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("research.not_found"));
    }

    @Test
    void startAnswers202WithTheRequestId() throws Exception {
        RequestId requestId = RequestId.newId();
        given(startResearch.start(PLAYER, ResearchId.of("GEN-LAB-1")))
                .willReturn(new StartOutcome(ResearchId.of("GEN-LAB-1"), requestId, ItemStatus.PAYMENT_PENDING));
        mvc.perform(post("/api/research/GEN-LAB-1/start").with(player()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.researchId").value("GEN-LAB-1"))
                .andExpect(jsonPath("$.requestId").value(requestId.toString()))
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"));
    }

    @Test
    void startErrorsHaveTheirFrozenCodesAndStatuses() throws Exception {
        expectStartError(new ResearchNotFoundException("X"), 404, "research.not_found");
        expectStartError(new ResearchLockedException("X"), 409, "research.locked");
        expectStartError(new ResearchAlreadyDoneException("X"), 409, "research.already_done");
        expectStartError(new ResearchBusyException("X"), 409, "research.busy");
    }

    private void expectStartError(RuntimeException error, int status, String code) throws Exception {
        given(startResearch.start(eq(PLAYER), any())).willThrow(error);
        mvc.perform(post("/api/research/GEN-LAB-2/start").with(player()))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void aBusyDatabaseIs503WithRetryAfter() throws Exception {
        given(startResearch.start(eq(PLAYER), any())).willThrow(new PessimisticLockingFailureException("55P03"));
        mvc.perform(post("/api/research/GEN-LAB-1/start").with(player()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("system.busy"));
    }

    @Test
    void labHasRateRangeAndFlag() throws Exception {
        given(getLab.lab(PLAYER)).willReturn(new LabView(LocalDate.of(2031, 1, 5), 734, 100_000, 2_000_000, false));
        mvc.perform(get("/api/research/lab").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ratePerMille").value(734))
                .andExpect(jsonPath("$.minRp").value(100_000))
                .andExpect(jsonPath("$.maxRp").value(2_000_000))
                .andExpect(jsonPath("$.convertedToday").value(false));
    }

    @Test
    void conversionAnswers202WithExpectedCash() throws Exception {
        LabConversion c = LabConversion.request(ConversionId.newId(), PLAYER, LocalDate.of(2031, 1, 5), 500_000, 0,
                new LabLimits(100_000, 1_000_000), NOW);
        given(convert.convert(PLAYER, 500_000)).willReturn(c);
        mvc.perform(post("/api/research/lab/conversions").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rp\":500000}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.conversionId").value(c.id().toString()))
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.rp").value(500_000))
                .andExpect(jsonPath("$.expectedCash").value(c.cash()));
        verify(convert).convert(PLAYER, 500_000);
    }

    @Test
    void conversionErrorsHaveTheirFrozenCodes() throws Exception {
        given(convert.convert(eq(PLAYER), anyLong())).willThrow(new LabAmountOutOfRangeException(5, 100_000, 1_000_000));
        mvc.perform(post("/api/research/lab/conversions").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rp\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("research.lab_amount_out_of_range"))
                .andExpect(jsonPath("$.minRp").value(100_000))
                .andExpect(jsonPath("$.maxRp").value(1_000_000));

        given(convert.convert(eq(PLAYER), anyLong())).willThrow(new LabLimitException(PLAYER));
        mvc.perform(post("/api/research/lab/conversions").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rp\":200000}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("research.lab_limit"));
    }

    @Test
    void aConversionWithoutRpIsABadRequest() throws Exception {
        mvc.perform(post("/api/research/lab/conversions").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        verifyNoInteractions(convert);
    }

    @Test
    void aForeignOrMalformedConversionIsNotFound() throws Exception {
        given(getLab.conversion(eq(PLAYER), any())).willThrow(new LabConversionNotFoundException("x"));
        mvc.perform(get("/api/research/lab/conversions/" + ConversionId.newId()).with(player()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/research/lab/conversions/not-a-uuid").with(player()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aConversionHasItsCash() throws Exception {
        LabConversion c = LabConversion.request(ConversionId.newId(), PLAYER, LocalDate.of(2031, 1, 5), 500_000, 0,
                new LabLimits(100_000, 1_000_000), NOW);
        given(getLab.conversion(PLAYER, c.id())).willReturn(c);
        mvc.perform(get("/api/research/lab/conversions/" + c.id()).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversionId").value(c.id().toString()))
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.rp").value(500_000))
                .andExpect(jsonPath("$.cash").value(c.cash()));
    }
}
