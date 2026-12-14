package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.application.port.in.BankView;
import com.airlinemanager.banking.application.port.in.ExtendLoanUseCase;
import com.airlinemanager.banking.application.port.in.GetBanksQuery;
import com.airlinemanager.banking.application.port.in.GetLoansQuery;
import com.airlinemanager.banking.application.port.in.QuoteLoanQuery;
import com.airlinemanager.banking.application.port.in.RepayLoanUseCase;
import com.airlinemanager.banking.application.port.in.ShortenLoanUseCase;
import com.airlinemanager.banking.application.port.in.TakeLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeLoanUseCase;
import com.airlinemanager.banking.config.SecurityConfig;
import com.airlinemanager.banking.domain.exception.AmountOverLimitException;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.DefaultedException;
import com.airlinemanager.banking.domain.exception.InvalidAmountException;
import com.airlinemanager.banking.domain.exception.InvalidTermException;
import com.airlinemanager.banking.domain.exception.LoanNotActiveException;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.exception.PaymentPendingException;
import com.airlinemanager.banking.domain.model.BankFixtures;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.BorrowerStanding;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanQuote;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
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
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = BankingController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class BankingControllerTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    @Autowired
    MockMvc mvc;

    @MockBean
    GetBanksQuery getBanks;
    @MockBean
    QuoteLoanQuery quote;
    @MockBean
    TakeLoanUseCase takeLoan;
    @MockBean
    GetLoansQuery getLoans;
    @MockBean
    RepayLoanUseCase repay;
    @MockBean
    ShortenLoanUseCase shorten;
    @MockBean
    ExtendLoanUseCase extend;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    static Loan loan() {
        return Loan.take(LoanId.newId(), PLAYER, BankFixtures.MINIBANK,
                LoanQuote.of(BankFixtures.MINIBANK, 1000, 100_000, 8), new BorrowerStanding(true, 0, false), NOW);
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get("/api/banking/banks")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getBanks);
    }

    @Test
    void banksInTheFrozenShape() throws Exception {
        given(getBanks.banks(PLAYER)).willReturn(List.of(new BankView(BankFixtures.HARBOUR, false, 0, 900,
                List.of(880, 890, 900, 910, 905, 899, 900))));
        mvc.perform(get("/api/banking/banks").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].bankId").value("HARBOUR"))
                .andExpect(jsonPath("$[0].name").value("Harbour Bank"))
                .andExpect(jsonPath("$[0].unlocked").value(false))
                .andExpect(jsonPath("$[0].unlockResearchId").value("GEN-BANK-1"))
                .andExpect(jsonPath("$[0].maxOutstanding").value(8_000_000))
                .andExpect(jsonPath("$[0].availableToBorrow").value(0))
                .andExpect(jsonPath("$[0].termsWeeks[3]").value(26))
                .andExpect(jsonPath("$[0].rate.currentBp").value(900))
                .andExpect(jsonPath("$[0].rate.minBp").value(600))
                .andExpect(jsonPath("$[0].rate.maxBp").value(1300))
                .andExpect(jsonPath("$[0].rate.last7DaysBp.length()").value(7));
    }

    @Test
    void quote() throws Exception {
        given(quote.quote(new BankId("MINIBANK"), 100_000, 8))
                .willReturn(LoanQuote.of(BankFixtures.MINIBANK, 1000, 100_000, 8));
        mvc.perform(get("/api/banking/quote").param("bankId", "MINIBANK").param("principal", "100000")
                        .param("termWeeks", "8").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annualRateBp").value(1080))
                .andExpect(jsonPath("$.charges").value(1661))
                .andExpect(jsonPath("$.total").value(101_661))
                .andExpect(jsonPath("$.weeklyPayment").value(12_708));
    }

    @Test
    void quoteErrors() throws Exception {
        given(quote.quote(any(), anyLong(), anyInt())).willThrow(new InvalidTermException("no"));
        mvc.perform(get("/api/banking/quote").param("bankId", "MINIBANK").param("principal", "100000")
                        .param("termWeeks", "5").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("banking.invalid_term"));
        mvc.perform(get("/api/banking/quote").param("bankId", "minibank!").param("principal", "100000")
                        .param("termWeeks", "8").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("banking.bank_not_found"));
        mvc.perform(get("/api/banking/quote").param("bankId", "MINIBANK").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void takeLoanIsAccepted() throws Exception {
        Loan loan = loan();
        given(takeLoan.take(new TakeLoanCommand(PLAYER, new BankId("MINIBANK"), 100_000, 8))).willReturn(loan);
        mvc.perform(post("/api/banking/loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bankId\":\"MINIBANK\",\"principal\":100000,\"termWeeks\":8}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.loanId").value(loan.id().toString()))
                .andExpect(jsonPath("$.status").value("PENDING_DISBURSEMENT"))
                .andExpect(jsonPath("$.principal").value(100_000))
                .andExpect(jsonPath("$.annualRateBp").value(1080))
                .andExpect(jsonPath("$.charges").value(1661))
                .andExpect(jsonPath("$.total").value(101_661))
                .andExpect(jsonPath("$.weeklyPayment").value(12_708));
    }

    @Test
    void takeLoanErrorCodes() throws Exception {
        String body = "{\"bankId\":\"MINIBANK\",\"principal\":100000,\"termWeeks\":8}";
        given(takeLoan.take(any())).willThrow(new BankLockedException("x"), new AmountOverLimitException("x"),
                new DefaultedException("x"), new InvalidAmountException("x"));
        String[][] expected = {{"409", "banking.bank_locked"}, {"409", "banking.amount_over_limit"},
                {"409", "banking.defaulted"}, {"400", "banking.invalid_amount"}};
        for (String[] e : expected) {
            mvc.perform(post("/api/banking/loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().is(Integer.parseInt(e[0])))
                    .andExpect(jsonPath("$.code").value(e[1]));
        }
        mvc.perform(post("/api/banking/loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bankId\":\"MINIBANK\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void loansAndOneLoan() throws Exception {
        Loan loan = loan();
        given(getLoans.loans(PLAYER)).willReturn(List.of(loan));
        given(getLoans.loan(PLAYER, loan.id())).willReturn(loan);
        mvc.perform(get("/api/banking/loans").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].loanId").value(loan.id().toString()))
                .andExpect(jsonPath("$[0].remaining").value(101_661))
                .andExpect(jsonPath("$[0].paymentPending").value(true));
        mvc.perform(get("/api/banking/loans/" + loan.id()).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bankId").value("MINIBANK"))
                .andExpect(jsonPath("$.weeksLeft").value(8))
                .andExpect(jsonPath("$.installments").isArray());
    }

    @Test
    void foreignOrMalformedLoanIdsAre404() throws Exception {
        LoanId foreign = LoanId.newId();
        given(getLoans.loan(PLAYER, foreign)).willThrow(new LoanNotFoundException("x"));
        mvc.perform(get("/api/banking/loans/" + foreign).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("banking.loan_not_found"));
        mvc.perform(get("/api/banking/loans/not-a-uuid").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("banking.loan_not_found"));
    }

    @Test
    void repaymentsAndRepayAll() throws Exception {
        LoanId id = LoanId.newId();
        RequestId request = new RequestId(UUID.randomUUID());
        given(repay.repay(PLAYER, id, 5_000L)).willReturn(request);
        given(repay.repay(eq(PLAYER), eq(id), isNull())).willReturn(request);
        mvc.perform(post("/api/banking/loans/" + id + "/repayments").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":5000}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.loanId").value(id.toString()))
                .andExpect(jsonPath("$.requestId").value(request.toString()));
        mvc.perform(post("/api/banking/loans/" + id + "/repay-all").with(player()))
                .andExpect(status().isAccepted());
        verify(repay).repay(eq(PLAYER), eq(id), isNull());
    }

    @Test
    void pendingPaymentIs409() throws Exception {
        LoanId id = LoanId.newId();
        given(shorten.shorten(PLAYER, id, 2)).willThrow(new PaymentPendingException("x"));
        mvc.perform(post("/api/banking/loans/" + id + "/shorten").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"weeks\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("banking.payment_pending"));
    }

    @Test
    void extendAnswersTheLoanDetail() throws Exception {
        Loan loan = loan();
        given(extend.extend(PLAYER, loan.id(), 2)).willReturn(loan);
        mvc.perform(post("/api/banking/loans/" + loan.id() + "/extend").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"weeks\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loanId").value(loan.id().toString()))
                .andExpect(jsonPath("$.weeksLeft").value(loan.weeksLeft()))
                .andExpect(jsonPath("$.installments").isArray());
    }

    @Test
    void extendErrorsMapToTheirCodes() throws Exception {
        LoanId id = LoanId.newId();
        given(extend.extend(PLAYER, id, 1)).willThrow(new LoanNotActiveException("x"));
        given(extend.extend(PLAYER, id, 2)).willThrow(new PaymentPendingException("x"));
        given(extend.extend(PLAYER, id, 99)).willThrow(new InvalidTermException("x"));
        given(extend.extend(PLAYER, id, 3)).willThrow(new LoanNotFoundException("x"));
        String[][] cases = {{"1", "409", "banking.loan_not_active"}, {"2", "409", "banking.payment_pending"},
                {"99", "400", "banking.invalid_term"}, {"3", "404", "banking.loan_not_found"}};
        for (String[] c : cases) {
            mvc.perform(post("/api/banking/loans/" + id + "/extend").with(player())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"weeks\":" + c[0] + "}"))
                    .andExpect(status().is(Integer.parseInt(c[1])))
                    .andExpect(jsonPath("$.code").value(c[2]));
        }
        mvc.perform(post("/api/banking/loans/not-a-uuid/extend").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"weeks\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("banking.loan_not_found"));
        mvc.perform(post("/api/banking/loans/" + id + "/extend").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void busyDatabaseIs503WithRetryAfter() throws Exception {
        given(getLoans.loans(PLAYER)).willThrow(new PessimisticLockingFailureException("lock timeout"));
        mvc.perform(get("/api/banking/loans").with(player()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("system.busy"));
    }
}
