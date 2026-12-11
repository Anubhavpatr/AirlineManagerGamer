package com.airlinemanager.auth.adapter.in.web;

import com.airlinemanager.auth.application.port.in.AuthenticatedUser;
import com.airlinemanager.auth.application.port.in.LogInUseCase;
import com.airlinemanager.auth.application.port.in.RegisterUserUseCase;
import com.airlinemanager.auth.config.SecurityConfig;
import com.airlinemanager.auth.domain.exception.InvalidCredentialsException;
import com.airlinemanager.auth.domain.exception.UsernameAlreadyTakenException;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    static final UserId ID = new UserId(UUID.fromString("6f1c2b8e-1f7a-4c3e-9b52-0a1d2e3f4a5b"));

    @Autowired MockMvc mvc;
    @MockBean RegisterUserUseCase registerUser;
    @MockBean LogInUseCase logIn;

    @Test
    void registerReturns201WithUserIdAndToken() throws Exception {
        given(registerUser.register(any())).willReturn(new AuthenticatedUser(ID, new Username("pilot1"), "jwt"));

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"pilot1","email":"pilot1@example.com","password":"correct-horse"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(ID.toString()))
                .andExpect(jsonPath("$.username").value("pilot1"))
                .andExpect(jsonPath("$.token").value("jwt"));
    }

    @Test
    void takenUsernameIs409ProblemWithCode() throws Exception {
        given(registerUser.register(any())).willThrow(new UsernameAlreadyTakenException());

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"pilot1","email":"pilot1@example.com","password":"correct-horse"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("identity.username_taken"));
    }

    @Test
    void shortPasswordIs400FromTheValueObject() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"pilot1","email":"pilot1@example.com","password":"short"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("identity.invalid_password"));
        verifyNoInteractions(registerUser);
    }

    @Test
    void missingFieldIs400RequestInvalid() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"pilot1","password":"correct-horse"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void badCredentialsAre401() throws Exception {
        given(logIn.logIn(any())).willThrow(new InvalidCredentialsException());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"pilot1","password":"wrong-horse"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("identity.invalid_credentials"));
    }

    @Test
    void malformedLoginInputIsTheSame401() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"ab","password":"x"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("identity.invalid_credentials"));
        verifyNoInteractions(logIn);
    }
}
