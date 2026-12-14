package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.ChangeServiceSettingUseCase;
import com.airlinemanager.operations.application.port.in.GetServicesQuery;
import com.airlinemanager.operations.application.port.in.ServicesView;
import com.airlinemanager.operations.config.SecurityConfig;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.exception.ServiceSettingLockedException;
import com.airlinemanager.operations.domain.model.PassengerService;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceCatalogue;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.operations.domain.model.ServiceSide;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Round 11 brief S-d: the services API's frozen shapes, error codes and their order. */
@WebMvcTest(value = ServicesController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class ServicesControllerTest {

    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final LocalDate MONDAY = LocalDate.parse("2026-12-14");
    static final Instant CHANGEABLE = Instant.parse("2026-12-15T10:00:00Z");

    @Autowired MockMvc mvc;
    @MockBean GetServicesQuery getServices;
    @MockBean ChangeServiceSettingUseCase changeSetting;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    static ServicesView view(LocalDate gameDay, Map<ServiceId, Integer> today, ServiceId pending, Integer next) {
        ServiceSettings settings = new ServiceSettings(today);
        List<ServicesView.Line> lines = new ArrayList<>();
        for (PassengerService s : ServiceCatalogue.ALL) {
            boolean p = s.serviceId() == pending;
            lines.add(new ServicesView.Line(s.serviceId(), s.group(), settings.of(s.serviceId()), p ? next : null,
                    p ? MONDAY.plusDays(1) : null, p ? CHANGEABLE : null, s.serviceId() == ServiceId.CLUB,
                    s.serviceId() == ServiceId.LOUNGES));
        }
        return new ServicesView(gameDay, lines, settings.points(), settings.costPerPassenger());
    }

    @Test
    void withoutATokenEveryPathIsUnauthorized() throws Exception {
        mvc.perform(get("/api/operations/services")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/operations/services/catalogue")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/operations/services/LOUNGES").contentType(MediaType.APPLICATION_JSON)
                .content("{\"setting\":1}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getServices, changeSetting);
    }

    @Test
    void servicesHaveTheFrozenShape() throws Exception {
        given(getServices.services(PLAYER)).willReturn(view(MONDAY, Map.of(ServiceId.SEAT_PITCH, -1), ServiceId.LOUNGES, 1));
        mvc.perform(get("/api/operations/services").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").value("2026-12-14"))
                .andExpect(jsonPath("$.services.length()").value(12))
                .andExpect(jsonPath("$.services[0].serviceId").value("DESKS"))
                .andExpect(jsonPath("$.services[0].group").value("GROUND"))
                .andExpect(jsonPath("$.services[0].setting").value(0))
                .andExpect(jsonPath("$.services[0].nextSetting").isEmpty())
                .andExpect(jsonPath("$.services[0].effectiveFrom").isEmpty())
                .andExpect(jsonPath("$.services[0].changeableAt").isEmpty())
                .andExpect(jsonPath("$.services[0].budgetUnlocked").value(false))
                .andExpect(jsonPath("$.services[0].premiumUnlocked").value(false))
                .andExpect(jsonPath("$.services[1].serviceId").value("LOUNGES"))
                .andExpect(jsonPath("$.services[1].nextSetting").value(1))
                .andExpect(jsonPath("$.services[1].effectiveFrom").value("2026-12-15"))
                .andExpect(jsonPath("$.services[1].changeableAt").value("2026-12-15T10:00:00Z"))
                .andExpect(jsonPath("$.services[1].premiumUnlocked").value(true))
                .andExpect(jsonPath("$.services[4].serviceId").value("SEAT_PITCH"))
                .andExpect(jsonPath("$.services[4].setting").value(-1))
                .andExpect(jsonPath("$.services[10].budgetUnlocked").value(true))
                .andExpect(jsonPath("$.services[11].serviceId").value("SAFETY_AUDITS"))
                .andExpect(jsonPath("$.points.COMFORT").value(-16))
                .andExpect(jsonPath("$.points.VALUE_FOR_MONEY").value(8))
                .andExpect(jsonPath("$.points.SAFETY").value(0))
                .andExpect(jsonPath("$.costPerPassenger").value(-2));
    }

    @Test
    void beforeTheClockStartsTheGameDayIsNull() throws Exception {
        given(getServices.services(PLAYER)).willReturn(view(null, Map.of(), null, null));
        mvc.perform(get("/api/operations/services").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameDay").isEmpty())
                .andExpect(jsonPath("$.costPerPassenger").value(0));
    }

    @Test
    void theCatalogueIsStatic() throws Exception {
        mvc.perform(get("/api/operations/services/catalogue").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(12))
                .andExpect(jsonPath("$[1].serviceId").value("LOUNGES"))
                .andExpect(jsonPath("$[1].group").value("GROUND"))
                .andExpect(jsonPath("$[1].mainCharacteristic").value("COMFORT"))
                .andExpect(jsonPath("$[1].mainPerStep").value(14))
                .andExpect(jsonPath("$[1].counterCharacteristic").value("VALUE_FOR_MONEY"))
                .andExpect(jsonPath("$[1].counterPerStep").value(7))
                .andExpect(jsonPath("$[1].costPerStep").value(2))
                .andExpect(jsonPath("$[7].mainCharacteristic").value("SAFETY"));
        verifyNoInteractions(getServices, changeSetting);
    }

    @Test
    void aChangeAnswersTheServicesBody() throws Exception {
        given(getServices.services(PLAYER)).willReturn(view(MONDAY, Map.of(), ServiceId.LOUNGES, 1));
        mvc.perform(put("/api/operations/services/LOUNGES").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setting\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services[1].nextSetting").value(1));
        verify(changeSetting).changeSetting(PLAYER, ServiceId.LOUNGES, 1);
    }

    @Test
    void anUnknownServiceIs404BeforeTheBodyIsRead() throws Exception {
        mvc.perform(put("/api/operations/services/CARGO_HOLD").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setting\":9}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("operations.unknown_service"));
        mvc.perform(put("/api/operations/services/lounges").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setting\":1}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(changeSetting);
    }

    @Test
    void aSettingIsAnIntegerFromMinusTwoToTwo() throws Exception {
        for (String body : List.of("{\"setting\":3}", "{\"setting\":-3}", "{\"setting\":\"1\"}", "{\"setting\":1.5}",
                "{\"setting\":null}", "{}", "{\"setting\":99999999999}")) {
            mvc.perform(put("/api/operations/services/LOUNGES").with(player()).contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("operations.invalid_setting"));
        }
        verifyNoInteractions(changeSetting);
    }

    @Test
    void lockedAndCooldownAreConflicts() throws Exception {
        given(changeSetting.changeSetting(PLAYER, ServiceId.LOUNGES, 2))
                .willThrow(new ServiceSettingLockedException(ServiceId.LOUNGES, ServiceSide.PREMIUM));
        mvc.perform(put("/api/operations/services/LOUNGES").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setting\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("operations.setting_locked"));
        given(changeSetting.changeSetting(any(), any(), anyInt()))
                .willThrow(new ServiceChangeCooldownException(ServiceId.DESKS, CHANGEABLE));
        mvc.perform(put("/api/operations/services/DESKS").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setting\":-1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("operations.service_change_cooldown"))
                .andExpect(jsonPath("$.changeableAt").value("2026-12-15T10:00:00Z"));
    }
}
