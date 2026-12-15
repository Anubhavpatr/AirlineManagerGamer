package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.wallet.application.port.in.CashFlowHistoryPage;
import com.airlinemanager.wallet.application.port.in.CashFlowHistoryRequest;
import com.airlinemanager.wallet.application.port.in.CashFlowSummaryRequest;
import com.airlinemanager.wallet.application.port.in.GetCashFlowHistoryQuery;
import com.airlinemanager.wallet.application.port.in.GetCashFlowSummaryQuery;
import com.airlinemanager.wallet.config.SecurityConfig;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.MovementOutcome;
import com.airlinemanager.wallet.domain.cashflow.ReasonTotal;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.RequestId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = CashFlowController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import({SecurityConfig.class, CashFlowControllerTest.Fakes.class})
class CashFlowControllerTest {

    static final PlayerId ME = new PlayerId(UUID.fromString("01a26388-4576-79b3-8de1-ae34a18ef963"));
    static final PlayerId OTHER = new PlayerId(UUID.fromString("01a26388-0000-7000-8000-000000000002"));
    static final Instant AT = Instant.parse("2026-12-13T08:15:30.123456Z");
    static final UUID REQUEST = UUID.fromString("01a2638a-1111-7111-8111-111111111111");

    /** Hand-written fakes of the two query ports: they record what the controller asked for. */
    @TestConfiguration
    static class Fakes {
        @Bean
        RecordingHistory recordingHistory() {
            return new RecordingHistory();
        }

        @Bean
        RecordingSummary recordingSummary() {
            return new RecordingSummary();
        }
    }

    static class RecordingHistory implements GetCashFlowHistoryQuery {
        final List<CashFlowHistoryRequest> requests = new ArrayList<>();
        CashFlowHistoryPage answer = new CashFlowHistoryPage(List.of(), Optional.empty());

        @Override
        public CashFlowHistoryPage history(CashFlowHistoryRequest request) {
            requests.add(request);
            return answer;
        }
    }

    /** Resolves and checks the period as the real service does, then folds the given totals. */
    static class RecordingSummary implements GetCashFlowSummaryQuery {
        static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");
        final List<CashFlowSummaryRequest> requests = new ArrayList<>();
        List<ReasonTotal> totals = List.of();

        @Override
        public CashFlowSummary summary(CashFlowSummaryRequest request) {
            requests.add(request);
            return CashFlowSummary.of(CashFlowPeriod.resolve(request.from(), request.to(), NOW), request.currency(),
                    totals);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired RecordingHistory history;
    @Autowired RecordingSummary summary;

    @BeforeEach
    void reset() {
        history.requests.clear();
        history.answer = new CashFlowHistoryPage(List.of(), Optional.empty());
        summary.requests.clear();
        summary.totals = List.of();
    }

    static RequestPostProcessor as(PlayerId player) {
        return jwt().jwt(j -> j.subject(player.toString()));
    }

    // --- transactions --------------------------------------------------------------------------

    @Test
    void transactionsDefaultToCashFiftyAndTheNewestPage() throws Exception {
        WalletMovement debit = new WalletMovement(new RequestId(REQUEST), AT, MovementOutcome.DEBITED, Currency.CASH,
                120_000, "route.open", 4_880_000, null);
        WalletMovement rejected = new WalletMovement(new RequestId(UUID.randomUUID()), AT.minusSeconds(1),
                MovementOutcome.DEBIT_REJECTED, Currency.CASH, 9_000_000, "hub.purchase", 5_000_000,
                "wallet.insufficient_funds");
        HistoryCursor next = rejected.cursor();
        history.answer = new CashFlowHistoryPage(List.of(debit, rejected), Optional.of(next));

        mvc.perform(get("/api/wallets/me/transactions").with(as(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].requestId").value(REQUEST.toString()))
                .andExpect(jsonPath("$.items[0].occurredAt").value("2026-12-13T08:15:30.123456Z"))
                .andExpect(jsonPath("$.items[0].outcome").value("DEBITED"))
                .andExpect(jsonPath("$.items[0].amount").value(-120_000))
                .andExpect(jsonPath("$.items[0].requestedAmount").value(120_000))
                .andExpect(jsonPath("$.items[0].reason").value("route.open"))
                .andExpect(jsonPath("$.items[0].category").value("network"))
                .andExpect(jsonPath("$.items[0].balanceAfter").value(4_880_000))
                .andExpect(jsonPath("$.items[0].rejectionCode").value(nullValue()))
                .andExpect(jsonPath("$.items[1].outcome").value("DEBIT_REJECTED"))
                .andExpect(jsonPath("$.items[1].amount").value(0))
                .andExpect(jsonPath("$.items[1].requestedAmount").value(9_000_000))
                .andExpect(jsonPath("$.items[1].rejectionCode").value("wallet.insufficient_funds"))
                .andExpect(jsonPath("$.nextCursor").value(next.encode()));

        assertThat(history.requests).containsExactly(new CashFlowHistoryRequest(ME, Currency.CASH, 50, null));
    }

    @Test
    void theLastPageHasANullCursor() throws Exception {
        mvc.perform(get("/api/wallets/me/transactions").with(as(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void currencyLimitAndCursorArePassedOn() throws Exception {
        HistoryCursor before = new HistoryCursor(AT, REQUEST);

        mvc.perform(get("/api/wallets/me/transactions").with(as(ME))
                        .param("currency", "CREDITS").param("limit", "100").param("before", before.encode()))
                .andExpect(status().isOk());

        assertThat(history.requests).containsExactly(new CashFlowHistoryRequest(ME, Currency.CREDITS, 100, before));
    }

    @Test
    void aBadLimitIs400InvalidLimit() throws Exception {
        for (String limit : new String[] {"0", "101", "-5", "abc", "", "1.5"}) {
            mvc.perform(get("/api/wallets/me/transactions").with(as(ME)).param("limit", limit))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("wallet.invalid_limit"));
        }
        assertThat(history.requests).isEmpty();
    }

    @Test
    void aBadCursorIs400InvalidCursor() throws Exception {
        for (String before : new String[] {"garbage!", "", "MjAyNg"}) {
            mvc.perform(get("/api/wallets/me/transactions").with(as(ME)).param("before", before))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("wallet.invalid_cursor"));
        }
        assertThat(history.requests).isEmpty();
    }

    @Test
    void anUnknownCurrencyIs400InvalidCurrency() throws Exception {
        mvc.perform(get("/api/wallets/me/transactions").with(as(ME)).param("currency", "EURO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("wallet.invalid_currency"));
        mvc.perform(get("/api/wallets/me/summary").with(as(ME)).param("currency", "cash"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("wallet.invalid_currency"));
    }

    // --- summary -------------------------------------------------------------------------------

    @Test
    void summaryHasTotalsAndEveryCategory() throws Exception {
        summary.totals = List.of(
                new ReasonTotal("flight.revenue", MovementOutcome.CREDITED, 300_000, 3),
                new ReasonTotal("aircraft.purchase", MovementOutcome.DEBITED, 2_000_000, 1));

        mvc.perform(get("/api/wallets/me/summary").with(as(ME))
                        .param("from", "2026-12-06T00:00:00Z").param("to", "2026-12-13T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-06T00:00:00Z"))
                .andExpect(jsonPath("$.to").value("2026-12-13T00:00:00Z"))
                .andExpect(jsonPath("$.income").value(300_000))
                .andExpect(jsonPath("$.expenses").value(2_000_000))
                .andExpect(jsonPath("$.net").value(-1_700_000))
                .andExpect(jsonPath("$.byCategory.length()").value(11))
                .andExpect(jsonPath("$.byCategory[0].category").value("flights"))
                .andExpect(jsonPath("$.byCategory[0].income").value(300_000))
                .andExpect(jsonPath("$.byCategory[0].expenses").value(0))
                .andExpect(jsonPath("$.byCategory[0].net").value(300_000))
                .andExpect(jsonPath("$.byCategory[0].count").value(3))
                .andExpect(jsonPath("$.byCategory[1].category").value("aircraft"))
                .andExpect(jsonPath("$.byCategory[1].net").value(-2_000_000))
                .andExpect(jsonPath("$.byCategory[8].category").value("staff"))
                .andExpect(jsonPath("$.byCategory[9].category").value("cargo"))
                .andExpect(jsonPath("$.byCategory[10].category").value("other"));

        assertThat(summary.requests).containsExactly(new CashFlowSummaryRequest(ME, Currency.CASH,
                Instant.parse("2026-12-06T00:00:00Z"), Instant.parse("2026-12-13T00:00:00Z")));
    }

    @Test
    void summaryWithoutARangeLeavesTheDefaultsToTheService() throws Exception {
        mvc.perform(get("/api/wallets/me/summary").with(as(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-06T12:00:00Z"))
                .andExpect(jsonPath("$.to").value("2026-12-13T12:00:00Z"));

        assertThat(summary.requests).containsExactly(new CashFlowSummaryRequest(ME, Currency.CASH, null, null));
    }

    @Test
    void anUnparsableOrBackwardsRangeIs400InvalidRange() throws Exception {
        mvc.perform(get("/api/wallets/me/summary").with(as(ME)).param("from", "yesterday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("wallet.invalid_range"));
        mvc.perform(get("/api/wallets/me/summary").with(as(ME)).param("to", "2026-12-13"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("wallet.invalid_range"));
        mvc.perform(get("/api/wallets/me/summary").with(as(ME))
                        .param("from", "2026-12-13T00:00:00Z").param("to", "2026-12-12T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("wallet.invalid_range"));
    }

    @Test
    void moreThanThirtyOneDaysIs400RangeTooLarge() throws Exception {
        mvc.perform(get("/api/wallets/me/summary").with(as(ME))
                        .param("from", "2026-11-01T00:00:00Z").param("to", "2026-12-02T00:00:01Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("wallet.range_too_large"));
    }

    // --- security ------------------------------------------------------------------------------

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/wallets/me/transactions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/wallets/me/summary")).andExpect(status().isUnauthorized());
        assertThat(history.requests).isEmpty();
        assertThat(summary.requests).isEmpty();
    }

    /** The player is the token's subject. There is no parameter or path that names another player. */
    @Test
    void aForeignPlayerCannotBeAddressed() throws Exception {
        mvc.perform(get("/api/wallets/me/transactions").with(as(ME)).param("playerId", OTHER.toString()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/wallets/me/summary").with(as(ME)).param("playerId", OTHER.toString()))
                .andExpect(status().isOk());
        assertThat(history.requests).extracting(CashFlowHistoryRequest::playerId).containsExactly(ME);
        assertThat(summary.requests).extracting(CashFlowSummaryRequest::playerId).containsExactly(ME);

        mvc.perform(get("/api/wallets/" + OTHER + "/transactions").with(as(ME))).andExpect(status().isNotFound());
        mvc.perform(get("/api/wallets/" + OTHER + "/summary").with(as(ME))).andExpect(status().isNotFound());
        assertThat(history.requests).hasSize(1);
        assertThat(summary.requests).hasSize(1);
    }

    @Test
    void aTokenWhoseSubjectIsNotAPlayerIdIs400() throws Exception {
        mvc.perform(get("/api/wallets/me/transactions").with(jwt().jwt(j -> j.subject("not-a-uuid"))))
                .andExpect(status().isBadRequest());
        assertThat(history.requests).isEmpty();
    }

    @Test
    void theEndpointsAreReadOnly() throws Exception {
        mvc.perform(post("/api/wallets/me/transactions").with(as(ME))).andExpect(status().isMethodNotAllowed());
        mvc.perform(post("/api/wallets/me/summary").with(as(ME))).andExpect(status().isMethodNotAllowed());
    }
}
