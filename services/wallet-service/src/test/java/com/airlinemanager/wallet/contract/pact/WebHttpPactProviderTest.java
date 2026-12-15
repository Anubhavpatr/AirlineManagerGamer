package com.airlinemanager.wallet.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.wallet.application.port.in.GetCashFlowHistoryQuery;
import com.airlinemanager.wallet.application.port.in.GetCashFlowSummaryQuery;
import com.airlinemanager.wallet.application.port.in.GetWalletQuery;
import com.airlinemanager.wallet.application.port.in.WalletView;
import com.airlinemanager.wallet.config.SecurityConfig;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary;
import com.airlinemanager.wallet.domain.cashflow.MovementOutcome;
import com.airlinemanager.wallet.domain.cashflow.ReasonTotal;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-wallet-service.json} (ADR 0034, round 10 brief P10-b): the
 * real {@code WalletController} and security in a {@code @WebMvcTest}, the query stubbed for the state's player; the
 * mocked JWT decoder makes the consumer's example token that player.
 * Message interactions of wallet-service are verified by {@code WalletMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("wallet-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest(properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WebHttpPactProviderTest {

    static final String PLAYER_ID = "11111111-2222-4333-8444-555555555555";
    static final PlayerId PLAYER = PlayerId.of(PLAYER_ID);
    static final String LOGGED_IN = "player " + PLAYER_ID + " is logged in";

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetWalletQuery getWallet;
    @MockBean GetCashFlowHistoryQuery cashFlowHistory;
    @MockBean GetCashFlowSummaryQuery cashFlowSummary;

    @BeforeEach
    void target(PactVerificationContext context) {
        given(jwtDecoder.decode(anyString())).willAnswer(invocation -> Jwt.withTokenValue(invocation.getArgument(0))
                .header("alg", "HS256").subject(PLAYER_ID).build());
        context.setTarget(new MockMvcTestTarget(mockMvc));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    /** Round 13 (brief U-f and U-g): one settled day of cargo, under the {@code cargo} category. */
    @State(LOGGED_IN + " and has cargo income")
    void cargoIncome() {
        Instant to = Instant.parse("2026-12-15T00:00:00Z");
        given(cashFlowSummary.summary(any())).willReturn(CashFlowSummary.of(CashFlowPeriod.resolve(null, to, to), CASH,
                List.of(new ReasonTotal("cargo.revenue", MovementOutcome.CREDITED, 56_304, 1))));
    }

    @State(LOGGED_IN + " and has a wallet")
    void hasWallet() {
        given(getWallet.getWallet(PLAYER)).willReturn(new WalletView(PLAYER, StartingBalances.of(Map.of(
                CASH, 51_003_523L, CREDITS, 1L, PRESTIGE, 2_800L, RESEARCH_POINTS, 26_200_000L)).balances()));
    }
}
