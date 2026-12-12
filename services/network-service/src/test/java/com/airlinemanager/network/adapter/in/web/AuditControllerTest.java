package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.application.port.in.GetAuditsQuery;
import com.airlinemanager.network.application.port.in.RequestAuditCommand;
import com.airlinemanager.network.application.port.in.RequestAuditUseCase;
import com.airlinemanager.network.config.SecurityConfig;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.AuditNotFoundException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteQuote;
import com.airlinemanager.network.domain.model.WeeklyDemand;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = AuditController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class AuditControllerTest {

    static final String PLAYER = "11111111-1111-1111-1111-111111111111";
    static final PlayerId PLAYER_ID = PlayerId.of(PLAYER);
    static final AuditId AUDIT_ID = AuditId.of("66666666-6666-6666-6666-666666666666");
    static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");
    static final AuditView PENDING = new AuditView(AUDIT_ID, new Iata("DXB"), new Iata("LHR"),
            AuditStatus.PENDING_PAYMENT, 50_000, null, T0, null, null);
    static final AuditView COMPLETED = new AuditView(AuditId.of("77777777-7777-7777-7777-777777777777"),
            new Iata("DXB"), new Iata("JFK"), AuditStatus.COMPLETED, 50_000, null, T0, T0.plusSeconds(2),
            new AuditResult(11_020, 9, 5, 3_600, new WeeklyDemand(4_000, 750, 250),
                    new RouteQuote(11_020, Money.cash(1_152_000), 51, Money.cash(564_480), 2, 43)));

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER));
    }

    @Autowired MockMvc mvc;
    @MockBean RequestAuditUseCase requestAudit;
    @MockBean GetAuditsQuery getAudits;

    @Test
    void requestIs202WithAuditIdStatusAndCost() throws Exception {
        given(requestAudit.request(new RequestAuditCommand(PLAYER_ID, new Iata("DXB"), new Iata("LHR"))))
                .willReturn(PENDING);

        mvc.perform(post("/api/network/audits").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"dxb\",\"to\":\"LHR\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$.auditId").value(AUDIT_ID.toString()))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.cost").value(50_000));
    }

    @Test
    void listReturnsTheContractShapeWithOptionalFilters() throws Exception {
        given(getAudits.listAudits(PLAYER_ID, new Iata("DXB"), null)).willReturn(List.of(COMPLETED, PENDING));

        mvc.perform(get("/api/network/audits").param("from", "dxb").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].length()").value(9))
                .andExpect(jsonPath("$[0].auditId").value("77777777-7777-7777-7777-777777777777"))
                .andExpect(jsonPath("$[0].from").value("DXB"))
                .andExpect(jsonPath("$[0].to").value("JFK"))
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].cost").value(50_000))
                .andExpect(jsonPath("$[0].cancelReason").isEmpty())
                .andExpect(jsonPath("$[0].requestedAt").value("2026-12-11T10:00:00Z"))
                .andExpect(jsonPath("$[0].completedAt").value("2026-12-11T10:00:02Z"))
                .andExpect(jsonPath("$[0].result.length()").value(10))
                .andExpect(jsonPath("$[0].result.distanceKm").value(11_020))
                .andExpect(jsonPath("$[0].result.routeCategory").value(9))
                .andExpect(jsonPath("$[0].result.trafficStars").value(5))
                .andExpect(jsonPath("$[0].result.taxPerFlight").value(3_600))
                .andExpect(jsonPath("$[0].result.demandEconomy").value(4_000))
                .andExpect(jsonPath("$[0].result.demandBusiness").value(750))
                .andExpect(jsonPath("$[0].result.demandFirst").value(250))
                .andExpect(jsonPath("$[0].result.grossPrice").value(1_152_000))
                .andExpect(jsonPath("$[0].result.discountPercent").value(51))
                .andExpect(jsonPath("$[0].result.price").value(564_480))
                .andExpect(jsonPath("$[1].result").isEmpty())
                .andExpect(jsonPath("$[1].completedAt").isEmpty());

        given(getAudits.listAudits(PLAYER_ID, null, null)).willReturn(List.of());
        mvc.perform(get("/api/network/audits").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    /** ADR 0015 amendment / ADR 0023: deprecated in favour of /api/operations/audits, still working. */
    @Test
    void everyAnswerIsMarkedDeprecatedAndStillWorks() throws Exception {
        given(requestAudit.request(any())).willReturn(PENDING);
        given(getAudits.listAudits(PLAYER_ID, null, null)).willReturn(List.of(PENDING));
        given(getAudits.getAudit(PLAYER_ID, AUDIT_ID)).willReturn(PENDING);
        String link = "</api/operations/audits>; rel=\"successor-version\"";

        mvc.perform(post("/api/network/audits").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"DXB\",\"to\":\"LHR\"}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Deprecation", "true"))
                .andExpect(header().string("Link", link));
        mvc.perform(get("/api/network/audits").with(player()))
                .andExpect(status().isOk())
                .andExpect(header().string("Deprecation", "true"))
                .andExpect(header().string("Link", link));
        mvc.perform(get("/api/network/audits/" + AUDIT_ID).with(player()))
                .andExpect(status().isOk())
                .andExpect(header().string("Deprecation", "true"));
        mvc.perform(get("/api/network/audits/nope").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Deprecation", "true"));
    }

    @Test
    void getOneAudit() throws Exception {
        given(getAudits.getAudit(PLAYER_ID, AUDIT_ID)).willReturn(PENDING);

        mvc.perform(get("/api/network/audits/" + AUDIT_ID).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auditId").value(AUDIT_ID.toString()));
    }

    @Test
    void unknownOrMalformedAuditIdIs404() throws Exception {
        given(getAudits.getAudit(any(), any())).willThrow(new AuditNotFoundException(AUDIT_ID.toString()));

        mvc.perform(get("/api/network/audits/" + AUDIT_ID).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.audit_not_found"));
        mvc.perform(get("/api/network/audits/nope").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.audit_not_found"));
    }

    @Test
    void requestErrors() throws Exception {
        mvc.perform(post("/api/network/audits").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"DXB\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        verifyNoInteractions(requestAudit);
        expectRequestError(new HubRequiredException(new Iata("DXB")), 409, "network.hub_required");
        expectRequestError(new TooCloseException(new Iata("DXB"), new Iata("SHJ"), 17, 100), 400, "network.too_close");
        expectRequestError(new SameAirportException(new Iata("DXB")), 400, "network.same_airport");
        expectRequestError(new AirportNotFoundException(new Iata("XXX")), 404, "network.airport_not_found");
    }

    void expectRequestError(RuntimeException error, int status, String code) throws Exception {
        willThrow(error).given(requestAudit).request(any());
        mvc.perform(post("/api/network/audits").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"DXB\",\"to\":\"LHR\"}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/network/audits")).andExpect(status().isUnauthorized());
        verifyNoInteractions(requestAudit, getAudits);
    }
}
