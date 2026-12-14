package com.airlinemanager.banking.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.banking.application.port.in.BankView;
import com.airlinemanager.banking.application.port.in.GetBanksQuery;
import com.airlinemanager.banking.application.port.in.GetLoansQuery;
import com.airlinemanager.banking.application.port.in.QuoteLoanQuery;
import com.airlinemanager.banking.application.port.in.RepayLoanUseCase;
import com.airlinemanager.banking.application.port.in.ExtendLoanUseCase;
import com.airlinemanager.banking.application.port.in.ShortenLoanUseCase;
import com.airlinemanager.banking.application.port.in.TakeLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeLoanUseCase;
import com.airlinemanager.banking.application.port.in.GetRatingQuery;
import com.airlinemanager.banking.application.port.in.QuoteMarketLoanQuery;
import com.airlinemanager.banking.application.port.in.RatingView;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanUseCase;
import com.airlinemanager.banking.config.SecurityConfig;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketQuote;
import com.airlinemanager.banking.domain.model.MarketStanding;
import com.airlinemanager.banking.domain.model.Rating;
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
import com.airlinemanager.banking.domain.model.LoanRules;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.banking.domain.model.WalletAnswer;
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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-banking-service.json} (ADR 0034, round 10 brief P10-b):
 * the real {@code BankingController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest}, the ports
 * stubbed for the state's player with real {@code Loan} aggregates (taken, disbursed, one installment paid).
 * Message interactions of banking-service are verified by {@code BankingMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("banking-service")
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
    static final LoanId LOAN = LoanId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e44");
    static final RequestId REQUEST = new RequestId(UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e55"));
    static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    static final Instant GAME = Instant.parse("2031-01-01T00:00:00Z");
    static final BankId MINIBANK = new BankId("MINIBANK");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetBanksQuery getBanks;
    @MockBean QuoteLoanQuery quote;
    @MockBean TakeLoanUseCase takeLoan;
    @MockBean GetLoansQuery getLoans;
    @MockBean RepayLoanUseCase repay;
    @MockBean ShortenLoanUseCase shorten;
    @MockBean ExtendLoanUseCase extend;
    @MockBean GetRatingQuery getRating;
    @MockBean QuoteMarketLoanQuery marketQuote;
    @MockBean TakeMarketLoanUseCase takeMarket;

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

    @State(LOGGED_IN + " and sees a locked bank")
    void lockedBank() {
        given(getBanks.banks(PLAYER)).willReturn(List.of(new BankView(BankFixtures.HARBOUR, false, 0, 900,
                List.of(880, 890, 900, 910, 905, 899, 900))));
    }

    @State(LOGGED_IN + " and sees the starter bank")
    void starterBank() {
        given(getBanks.banks(PLAYER)).willReturn(List.of(new BankView(BankFixtures.MINIBANK, true, 2_000_000, 1000,
                List.of(1000, 1000, 1000, 1000, 1000, 1000, 1000))));
    }

    @State(LOGGED_IN + " and can borrow from MINIBANK")
    void canBorrow() {
        given(quote.quote(MINIBANK, 100_000, 8)).willReturn(LoanQuote.of(BankFixtures.MINIBANK, 1000, 100_000, 8));
        given(quote.quote(MINIBANK, 100_000, 5)).willThrow(new InvalidTermException("MINIBANK offers no 5 weeks"));
        given(takeLoan.take(new TakeLoanCommand(PLAYER, MINIBANK, 100_000, 8))).willReturn(taken());
    }

    @State(LOGGED_IN + " and is refused a loan")
    void refused() {
        // Round 12 part 2: a market loan or quote at a locked bank (any bank but MINIBANK) is bank_locked; at
        // MINIBANK the player has a defaulted loan.
        given(takeMarket.take(any())).willAnswer(invocation -> refusedMarket(
                invocation.getArgument(0, TakeMarketLoanCommand.class).bankId()));
        given(marketQuote.quote(eq(PLAYER), any(), anyLong(), anyInt()))
                .willAnswer(invocation -> refusedMarket(invocation.getArgument(1, BankId.class)));
        given(takeLoan.take(new TakeLoanCommand(PLAYER, new BankId("HARBOUR"), 100_000, 8)))
                .willThrow(new BankLockedException("HARBOUR is locked"));
        given(takeLoan.take(new TakeLoanCommand(PLAYER, MINIBANK, 9_000_000, 8)))
                .willThrow(new AmountOverLimitException("over the limit"));
        given(takeLoan.take(new TakeLoanCommand(PLAYER, MINIBANK, 100_000, 5)))
                .willThrow(new InvalidTermException("no 5 weeks"));
        given(takeLoan.take(new TakeLoanCommand(PLAYER, MINIBANK, 1, 8)))
                .willThrow(new InvalidAmountException("below the minimum"));
        given(takeLoan.take(new TakeLoanCommand(PLAYER, MINIBANK, 100_000, 9)))
                .willThrow(new DefaultedException("a loan is in default"));
    }

    @State(LOGGED_IN + " and has an active loan")
    void activeLoan() {
        Loan loan = withPaidInstallment();
        given(getLoans.loans(PLAYER)).willReturn(List.of(active()));
        given(getLoans.loan(PLAYER, LOAN)).willReturn(loan);
        given(repay.repay(PLAYER, LOAN, 5_000L)).willReturn(REQUEST);
        given(repay.repay(eq(PLAYER), eq(LOAN), isNull())).willReturn(REQUEST);
        given(repay.repay(PLAYER, LOAN, 999_999_999L)).willThrow(new InvalidAmountException("more than owed"));
        given(shorten.shorten(PLAYER, LOAN, 2)).willAnswer(invocation -> {
            Loan shorter = withPaidInstallment();
            shorter.shorten(2, NOW);
            return shorter;
        });
        given(shorten.shorten(PLAYER, LOAN, 8)).willThrow(new InvalidTermException("not that many weeks left"));
        given(extend.extend(PLAYER, LOAN, 4)).willAnswer(invocation -> {
            Loan longer = withPaidInstallment();
            longer.extend(4, 52, NOW);
            return longer;
        });
        given(extend.extend(PLAYER, LOAN, 99)).willThrow(new InvalidTermException("beyond the longest term"));
        LoanId missing = LoanId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e94");
        given(extend.extend(PLAYER, missing, 4)).willThrow(new LoanNotFoundException("no such loan"));
    }

    @State(LOGGED_IN + " and has a loan that is no longer active")
    void loanNotActive() {
        given(extend.extend(PLAYER, LOAN, 4)).willThrow(new LoanNotActiveException("the loan is closed"));
    }

    @State(LOGGED_IN + " and has a loan with a payment pending")
    void paymentPending() {
        given(repay.repay(PLAYER, LOAN, 6_000L)).willThrow(new PaymentPendingException("a payment is pending"));
        given(shorten.shorten(PLAYER, LOAN, 2)).willThrow(new PaymentPendingException("a payment is pending"));
        given(extend.extend(PLAYER, LOAN, 4)).willThrow(new PaymentPendingException("a payment is pending"));
    }

    // --- round 12 part 2 (finance agent): the credit rating and market loans (brief M-e) -----------------------
    // The quote and the market loan answer from the real domain (MarketQuote, Loan.takeMarket) for whatever the
    // request carries: an unknown term is banking.invalid_term, a small principal banking.invalid_amount, a missing or
    // fractional forecast banking.invalid_forecast.

    static final LocalDate TODAY = LocalDate.of(2031, 1, 1);
    static final LoanId MARKET_LOAN = LoanId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66");

    @State(LOGGED_IN + " and has a BB rating and no market loan")
    void bbRatingNoMarketLoan() {
        given(getRating.rating(PLAYER)).willReturn(new RatingView(Rating.BB, 25, 0, null, List.of()));
        quoteFromTheDomain(Rating.BB);
        given(takeMarket.take(any())).willAnswer(invocation ->
                marketLoan(invocation.getArgument(0, TakeMarketLoanCommand.class), Rating.BB, true, false));
    }

    @State(LOGGED_IN + " and has a market loan waiting for its forecast day")
    void marketLoanWaiting() {
        Loan loan = activeMarketLoan();
        given(getRating.rating(PLAYER)).willReturn(new RatingView(Rating.BB, 25, loan.outstanding(),
                loan.forecast().orElseThrow(), List.of()));
        quoteFromTheDomain(Rating.BB);
        given(takeMarket.take(any())).willAnswer(invocation -> marketLoan(
                invocation.getArgument(0, TakeMarketLoanCommand.class), Rating.BB, true, true));
        given(getLoans.loans(PLAYER)).willReturn(List.of(loan));
        given(getLoans.loan(PLAYER, MARKET_LOAN)).willReturn(loan);
    }

    @State(LOGGED_IN + " and has a judged market loan")
    void judgedMarketLoan() {
        judged(260_000L);
    }

    @State(LOGGED_IN + " and has a judged market loan without a result")
    void judgedMarketLoanWithoutResult() {
        judged(null);
    }

    @State(LOGGED_IN + " and has a C rating")
    void cRating() {
        given(getRating.rating(PLAYER)).willReturn(new RatingView(Rating.C, 5, 0, null, List.of()));
        quoteFromTheDomain(Rating.C);
        given(takeMarket.take(any())).willAnswer(invocation -> marketLoan(
                invocation.getArgument(0, TakeMarketLoanCommand.class), Rating.C, true, false));
    }

    @State(LOGGED_IN + " and has no results yet")
    void noResultsYet() {
        given(getRating.rating(PLAYER)).willReturn(new RatingView(Rating.BB, 25, 0, null, List.of()));
        given(marketQuote.quote(eq(PLAYER), any(), anyLong(), anyInt())).willAnswer(invocation -> {
            MarketQuote quote = MarketQuote.of(bank(invocation.getArgument(1, BankId.class)), 1000,
                    invocation.getArgument(2, Long.class), invocation.getArgument(3, Integer.class), Rating.BB, TODAY);
            new MarketStanding(Rating.BB, 0, false, false).requireQuotable(quote.quote().principal());
            return quote;
        });
        given(takeMarket.take(any())).willAnswer(invocation -> marketLoan(
                invocation.getArgument(0, TakeMarketLoanCommand.class), Rating.BB, false, false));
    }

    private void judged(Long actual) {
        Loan loan = activeMarketLoan();
        CreditRating rating = CreditRating.start(PLAYER, NOW);
        rating.judge(loan.forecast().orElseThrow(), actual, NOW.plusSeconds(3_600));
        given(getRating.rating(PLAYER)).willReturn(new RatingView(rating.rating(), rating.score(), loan.outstanding(),
                null, CreditRating.history(List.of(loan.forecast().orElseThrow()), GetRatingQuery.MAX_JUDGEMENTS)));
        quoteFromTheDomain(rating.rating());
        given(getLoans.loans(PLAYER)).willReturn(List.of(loan));
        given(getLoans.loan(PLAYER, MARKET_LOAN)).willReturn(loan);
    }

    private void quoteFromTheDomain(Rating rating) {
        given(marketQuote.quote(eq(PLAYER), any(), anyLong(), anyInt())).willAnswer(invocation -> {
            MarketQuote quote = MarketQuote.of(bank(invocation.getArgument(1, BankId.class)), 1000,
                    invocation.getArgument(2, Long.class), invocation.getArgument(3, Integer.class), rating, TODAY);
            new MarketStanding(rating, 0, false, true).requireQuotable(quote.quote().principal());
            return quote;
        });
    }

    static Loan marketLoan(TakeMarketLoanCommand c, Rating rating, boolean results, boolean pending) {
        Bank bank = bank(c.bankId());
        MarketQuote quote = MarketQuote.of(bank, 1000, c.principal(), c.termWeeks(), rating, TODAY);
        return Loan.takeMarket(MARKET_LOAN, PLAYER, bank, quote, new BorrowerStanding(true, 0, false),
                new MarketStanding(rating, 0, pending, results), c.forecast(), NOW);
    }

    static Loan activeMarketLoan() {
        Loan loan = marketLoan(new TakeMarketLoanCommand(PLAYER, MINIBANK, 100_000, 4, 250_000L), Rating.BB, true,
                false);
        loan.applyAnswer(WalletAnswer.CREDITED, loan.disburseRequestId(), GAME, NOW);
        return loan;
    }

    static Bank bank(BankId id) {
        return BankFixtures.ALL.stream().filter(b -> b.id().equals(id)).findFirst()
                .orElseThrow(() -> new BankNotFoundException("No bank " + id));
    }

    static Object refusedMarket(BankId bankId) {
        if (!MINIBANK.equals(bankId)) {
            throw new BankLockedException(bankId + " is locked");
        }
        throw new DefaultedException("a loan is in default");
    }

    static Loan taken() {
        return Loan.take(LOAN, PLAYER, BankFixtures.MINIBANK, LoanQuote.of(BankFixtures.MINIBANK, 1000, 100_000, 8),
                new BorrowerStanding(true, 0, false), NOW);
    }

    static Loan active() {
        Loan loan = taken();
        loan.applyAnswer(WalletAnswer.CREDITED, loan.disburseRequestId(), GAME, NOW);
        return loan;
    }

    static Loan withPaidInstallment() {
        Loan loan = active();
        Instant due = GAME.plus(LoanRules.GAME_WEEK);
        loan.requestInstallment(due, NOW);
        loan.applyAnswer(WalletAnswer.DEBITED, loan.pendingRequestId().orElseThrow(), due, NOW);
        return loan;
    }
}
