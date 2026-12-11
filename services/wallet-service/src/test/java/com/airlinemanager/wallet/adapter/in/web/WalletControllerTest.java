package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.wallet.application.port.in.GetWalletQuery;
import com.airlinemanager.wallet.application.port.in.WalletView;
import com.airlinemanager.wallet.config.SecurityConfig;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = WalletController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WalletControllerTest {

    static final PlayerId ID = new PlayerId(UUID.fromString("01a26388-4576-79b3-8de1-ae34a18ef963"));

    @Autowired MockMvc mvc;
    @MockBean GetWalletQuery getWallet;

    @Test
    void meReturnsTheCurrencyBarOfTheTokenSubject() throws Exception {
        given(getWallet.getWallet(ID)).willReturn(new WalletView(ID, StartingBalances.of(Map.of(
                CASH, 51_003_523L, CREDITS, 1L, PRESTIGE, 2_800L, RESEARCH_POINTS, 26_200_000L)).balances()));

        mvc.perform(get("/api/wallets/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerId").value(ID.toString()))
                .andExpect(jsonPath("$.cash").value(51_003_523))
                .andExpect(jsonPath("$.credits").value(1))
                .andExpect(jsonPath("$.prestige").value(2_800))
                .andExpect(jsonPath("$.researchPoints").value(26_200_000));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/wallets/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getWallet);
    }

    @Test
    void walletNotOpenedYetIs404ProblemWithCode() throws Exception {
        given(getWallet.getWallet(ID)).willThrow(new WalletNotFoundException(ID));

        mvc.perform(get("/api/wallets/me").with(jwt().jwt(j -> j.subject(ID.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("wallet.not_found"));
    }

    /** Players must not be able to mint money: credits and debits arrive only as Kafka commands. */
    @Test
    void thereIsNoEndpointToCreditOrDebit() throws Exception {
        var player = jwt().jwt(j -> j.subject(ID.toString()));
        String body = "{\"currency\":\"CASH\",\"amount\":1000000}";

        mvc.perform(post("/api/wallets/me").with(player).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isMethodNotAllowed());
        for (String path : new String[] {"/api/wallets/me/credit", "/api/wallets/me/debit",
                "/api/wallets/me/credits", "/api/wallets/me/debits"}) {
            mvc.perform(post(path).with(player).contentType(APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound());
        }
        verifyNoInteractions(getWallet);
    }
}
