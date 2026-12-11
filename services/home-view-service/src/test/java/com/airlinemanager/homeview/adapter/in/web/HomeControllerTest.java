package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.config.SecurityConfig;
import com.airlinemanager.homeview.domain.exception.HomeDashboardNotReadyException;
import com.airlinemanager.homeview.domain.model.GameTime;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.PlayerSection;
import com.airlinemanager.homeview.domain.model.WalletSection;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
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
    void notReadyIs404ProblemWithCode() throws Exception {
        given(getDashboard.getDashboard(ID)).willThrow(new HomeDashboardNotReadyException(ID));

        mvc.perform(get("/api/home/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("home.not_ready"));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/home/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getDashboard, getGameTime);
    }
}
