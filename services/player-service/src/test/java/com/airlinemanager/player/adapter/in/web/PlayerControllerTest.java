package com.airlinemanager.player.adapter.in.web;

import com.airlinemanager.player.application.port.in.GetPlayerProfileQuery;
import com.airlinemanager.player.application.port.in.PlayerProfile;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileCommand;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileUseCase;
import com.airlinemanager.player.config.SecurityConfig;
import com.airlinemanager.player.domain.exception.PlayerNotFoundException;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = PlayerController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class PlayerControllerTest {

    static final PlayerId ID = new PlayerId(UUID.fromString("01a26388-4576-79b3-8de1-ae34a18ef963"));

    @Autowired MockMvc mvc;
    @MockBean GetPlayerProfileQuery getProfile;
    @MockBean UpdatePlayerProfileUseCase updateProfile;

    PlayerProfile profile(String name, String avatar) {
        return new PlayerProfile(ID, new DisplayName(name), Optional.ofNullable(avatar).map(AvatarUrl::new),
                new Rank(3), Instant.parse("2026-12-11T04:14:51Z"));
    }

    @Test
    void meReturnsTheProfileOfTheTokenSubject() throws Exception {
        given(getProfile.getProfile(ID)).willReturn(profile("pilot1", null));

        mvc.perform(get("/api/players/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.displayName").value("pilot1"))
                .andExpect(jsonPath("$.avatarUrl").doesNotExist())
                .andExpect(jsonPath("$.rank").value(3));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/players/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getProfile);
    }

    @Test
    void playerNotCreatedYetIs404ProblemWithCode() throws Exception {
        given(getProfile.getProfile(ID)).willThrow(new PlayerNotFoundException(ID));

        mvc.perform(get("/api/players/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("player.not_found"));
    }

    @Test
    void updateProfileUsesTheTokenSubjectNotTheBody() throws Exception {
        given(updateProfile.updateProfile(any())).willReturn(profile("Captain One", "https://cdn.example.com/a.png"));

        mvc.perform(put("/api/players/me/profile").with(jwt().jwt(j -> j.subject(ID.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"00000000-0000-0000-0000-000000000000","displayName":"Captain One",
                                 "avatarUrl":"https://cdn.example.com/a.png"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Captain One"))
                .andExpect(jsonPath("$.avatarUrl").value("https://cdn.example.com/a.png"));

        ArgumentCaptor<UpdatePlayerProfileCommand> captor = ArgumentCaptor.forClass(UpdatePlayerProfileCommand.class);
        verify(updateProfile).updateProfile(captor.capture());
        assertThat(captor.getValue().playerId()).isEqualTo(ID);
    }

    @Test
    void invalidAvatarIs400FromTheValueObject() throws Exception {
        mvc.perform(put("/api/players/me/profile").with(jwt().jwt(j -> j.subject(ID.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName":"Captain One","avatarUrl":"http://insecure.example.com/a.png"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("player.invalid_avatar_url"));
        verifyNoInteractions(updateProfile);
    }

    @Test
    void missingDisplayNameIs400RequestInvalid() throws Exception {
        mvc.perform(put("/api/players/me/profile").with(jwt().jwt(j -> j.subject(ID.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }
}
