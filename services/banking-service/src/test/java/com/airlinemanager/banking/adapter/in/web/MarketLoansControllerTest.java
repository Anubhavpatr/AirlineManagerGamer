package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.application.port.in.GetLoansQuery;
import com.airlinemanager.banking.application.port.in.GetRatingQuery;
import com.airlinemanager.banking.application.port.in.QuoteMarketLoanQuery;
import com.airlinemanager.banking.application.port.in.RatingView;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanUseCase;
import com.airlinemanager.banking.config.SecurityConfig;
import com.airlinemanager.banking.domain.exception.ForecastPendingException;
import com.airlinemanager.banking.domain.exception.InvalidForecastException;
import com.airlinemanager.banking.domain.exception.MarketCapacityExceededException;
import com.airlinemanager.banking.domain.exception.NoResultsYetException;
import com.airlinemanager.banking.domain.model.BankFixtures;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.BorrowerStanding;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.MarketQuote;
import com.airlinemanager.banking.domain.model.MarketStanding;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.Rating;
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
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Round 12 part 2 (brief M-d): the rating, the market quote and the market loan in their frozen shapes. */
@WebMvcTest(value = {MarketLoansController.class, BankingController.class}, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class MarketLoansControllerTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2031, 1, 1);
    static final BankId MINIBANK = new BankId("MINIBANK");

    @Autowired MockMvc mvc;
    @MockBean GetRatingQuery getRating;
    @MockBean QuoteMarketLoanQuery quote;
    @MockBean TakeMarketLoanUseCase take;
    @MockBean GetLoansQuery getLoans;
    @MockBean com.airlinemanager.banking.application.port.in.GetBanksQuery getBanks;
    @MockBean com.airlinemanager.banking.application.port.in.QuoteLoanQuery expressQuote;
    @MockBean com.airlinemanager.banking.application.port.in.TakeLoanUseCase takeExpress;
    @MockBean com.airlinemanager.banking.application.port.in.RepayLoanUseCase repay;
    @MockBean com.airlinemanager.banking.application.port.in.ShortenLoanUseCase shorten;
    @MockBean com.airlinemanager.banking.application.port.in.ExtendLoanUseCase extend;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER.toString()));
    }

    static Loan marketLoan(Long forecast) {
        return Loan.takeMarket(LoanId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66"), PLAYER, BankFixtures.MINIBANK,
                MarketQuote.of(BankFixtures.MINIBANK, 1000, 100_000, 4, Rating.BB, TODAY),
                new BorrowerStanding(true, 0, false), new MarketStanding(Rating.BB, 0, false, true), forecast, NOW);
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get("/api/banking/rating")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getRating);
    }

    @Test
    void ratingOfANewPlayer() throws Exception {
        given(getRating.rating(PLAYER)).willReturn(new RatingView(Rating.BB, 25, 0, null, List.of()));
        mvc.perform(get("/api/banking/rating").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value("BB"))
                .andExpect(jsonPath("$.score").value(25))
                .andExpect(jsonPath("$.ratingFloor").value(20))
                .andExpect(jsonPath("$.nextRatingAt").value(30))
                .andExpect(jsonPath("$.marketCapacity").value(500_000))
                .andExpect(jsonPath("$.marketOutstanding").value(0))
                .andExpect(jsonPath("$.pending").isEmpty())
                .andExpect(jsonPath("$.judgements.length()").value(0));
    }

    @Test
    void ratingWithAPendingForecastAndAJudgement() throws Exception {
        MarketForecast pending = marketLoan(250_000L).forecast().orElseThrow();
        MarketForecast judged = MarketForecast.restore(LoanId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e77"), PLAYER,
                LocalDate.of(2030, 12, 20), 100_000, null, -10, NOW);
        given(getRating.rating(PLAYER)).willReturn(new RatingView(Rating.AAA, 65, 101_000, pending,
                CreditRating.history(List.of(judged), 10)));
        mvc.perform(get("/api/banking/rating").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextRatingAt").isEmpty())
                .andExpect(jsonPath("$.ratingFloor").value(60))
                .andExpect(jsonPath("$.pending.loanId").value("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66"))
                .andExpect(jsonPath("$.pending.forecastGameDay").value("2031-01-09"))
                .andExpect(jsonPath("$.pending.forecast").value(250_000))
                .andExpect(jsonPath("$.judgements[0].loanId").value("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e77"))
                .andExpect(jsonPath("$.judgements[0].actual").isEmpty())
                .andExpect(jsonPath("$.judgements[0].scoreChange").value(-10))
                .andExpect(jsonPath("$.judgements[0].ratingAfter").value("B"));
    }

    @Test
    void marketQuote() throws Exception {
        given(quote.quote(PLAYER, MINIBANK, 100_000, 4))
                .willReturn(MarketQuote.of(BankFixtures.MINIBANK, 1000, 100_000, 4, Rating.BB, TODAY));
        mvc.perform(get("/api/banking/market-quote").param("bankId", "MINIBANK").param("principal", "100000")
                        .param("termWeeks", "4").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bankId").value("MINIBANK"))
                .andExpect(jsonPath("$.principal").value(100_000))
                .andExpect(jsonPath("$.termWeeks").value(4))
                .andExpect(jsonPath("$.annualRateBp").value(1100))
                .andExpect(jsonPath("$.ratingAdjustmentBp").value(100))
                .andExpect(jsonPath("$.charges").value(846))
                .andExpect(jsonPath("$.total").value(100_846))
                .andExpect(jsonPath("$.weeklyPayment").value(25_212))
                .andExpect(jsonPath("$.rating").value("BB"))
                .andExpect(jsonPath("$.forecastGameDay").value("2031-01-09"));
    }

    @Test
    void marketQuoteErrors() throws Exception {
        given(quote.quote(eq(PLAYER), any(), anyLong(), anyInt()))
                .willThrow(new MarketCapacityExceededException(0, 0, "C"));
        mvc.perform(get("/api/banking/market-quote").param("bankId", "MINIBANK").param("principal", "100000")
                        .param("termWeeks", "4").with(player()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("banking.market_capacity_exceeded"))
                .andExpect(jsonPath("$.capacity").value(0))
                .andExpect(jsonPath("$.outstanding").value(0));
        mvc.perform(get("/api/banking/market-quote").param("bankId", "MINIBANK").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
    }

    @Test
    void takeAMarketLoan() throws Exception {
        given(take.take(new TakeMarketLoanCommand(PLAYER, MINIBANK, 100_000, 4, 250_000L)))
                .willReturn(marketLoan(250_000L));
        mvc.perform(post("/api/banking/market-loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bankId\":\"MINIBANK\",\"principal\":100000,\"termWeeks\":4,\"forecast\":250000}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.loanId").value("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66"))
                .andExpect(jsonPath("$.status").value("PENDING_DISBURSEMENT"))
                .andExpect(jsonPath("$.annualRateBp").value(1100))
                .andExpect(jsonPath("$.kind").value("MARKET"))
                .andExpect(jsonPath("$.forecast.forecastGameDay").value("2031-01-09"))
                .andExpect(jsonPath("$.forecast.forecast").value(250_000))
                .andExpect(jsonPath("$.forecast.actual").isEmpty())
                .andExpect(jsonPath("$.forecast.scoreChange").isEmpty());
    }

    @Test
    void aNegativeForecastIsAForecast() throws Exception {
        given(take.take(any())).willReturn(marketLoan(-5_000L));
        mvc.perform(post("/api/banking/market-loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bankId\":\"MINIBANK\",\"principal\":100000,\"termWeeks\":4,\"forecast\":-5000}"))
                .andExpect(status().isAccepted());
        verify(take).take(new TakeMarketLoanCommand(PLAYER, MINIBANK, 100_000, 4, -5_000L));
    }

    @Test
    void aMissingFractionalOrTextForecastReachesTheDomainAsNull() throws Exception {
        given(take.take(new TakeMarketLoanCommand(PLAYER, MINIBANK, 100_000, 4, null)))
                .willThrow(new InvalidForecastException("A market loan needs a forecast"));
        for (String forecast : List.of("", ",\"forecast\":null", ",\"forecast\":12.5", ",\"forecast\":\"x\"")) {
            mvc.perform(post("/api/banking/market-loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"bankId\":\"MINIBANK\",\"principal\":100000,\"termWeeks\":4" + forecast + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("banking.invalid_forecast"));
        }
    }

    @Test
    void marketLoanConflicts() throws Exception {
        given(take.take(new TakeMarketLoanCommand(PLAYER, MINIBANK, 100_000, 4, 1L)))
                .willThrow(new ForecastPendingException("one at a time"));
        given(take.take(new TakeMarketLoanCommand(PLAYER, MINIBANK, 100_000, 4, 2L)))
                .willThrow(new NoResultsYetException("nothing yet"));
        expectConflict(1, "banking.forecast_pending");
        expectConflict(2, "banking.no_results_yet");
    }

    private void expectConflict(long forecast, String code) throws Exception {
        mvc.perform(post("/api/banking/market-loans").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bankId\":\"MINIBANK\",\"principal\":100000,\"termWeeks\":4,\"forecast\":"
                                + forecast + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void loansCarryKindAndForecast() throws Exception {
        Loan express = BankingControllerTest.loan();
        given(getLoans.loans(PLAYER)).willReturn(List.of(marketLoan(250_000L), express));
        mvc.perform(get("/api/banking/loans").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].kind").value("MARKET"))
                .andExpect(jsonPath("$[0].forecast.forecast").value(250_000))
                .andExpect(jsonPath("$[0].forecast.actual").isEmpty())
                .andExpect(jsonPath("$[1].kind").value("EXPRESS"))
                .andExpect(jsonPath("$[1].forecast").isEmpty());
    }
}
