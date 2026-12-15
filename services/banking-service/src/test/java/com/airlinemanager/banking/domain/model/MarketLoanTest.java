package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.event.DisbursementRequested;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.DefaultedException;
import com.airlinemanager.banking.domain.exception.ForecastPendingException;
import com.airlinemanager.banking.domain.exception.InvalidForecastException;
import com.airlinemanager.banking.domain.exception.MarketCapacityExceededException;
import com.airlinemanager.banking.domain.exception.NoResultsYetException;
import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.airlinemanager.banking.domain.model.BankFixtures.MINIBANK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Brief M-a and M-b: the market quote (adjustment, 100 bp floor), the market standing and {@code Loan.takeMarket}. */
class MarketLoanTest {

    static final PlayerId PLAYER = PlayerId.of("33333333-3333-3333-3333-333333333333");
    static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2031, 1, 1);
    static final BorrowerStanding OPEN = new BorrowerStanding(true, 0, false);

    @ParameterizedTest(name = "{0}: daily 1000 over 4 weeks -> {1} bp")
    @CsvSource({"C, 1200", "B, 1200", "BB, 1100", "BBB, 1000", "A, 950", "AA, 900", "AAA, 850"})
    void theRatingMovesTheRate(Rating rating, int rate) {
        MarketQuote q = MarketQuote.of(MINIBANK, 1000, 100_000, 4, rating, TODAY);
        assertThat(q.quote().annualRateBp()).isEqualTo(rate);
        assertThat(q.ratingAdjustmentBp()).isEqualTo(rating.rateAdjustmentBp());
        assertThat(q.forecastGameDay()).isEqualTo(LocalDate.of(2031, 1, 9));
        assertThat(q.quote().charges()).isEqualTo(LoanQuote.charges(100_000, rate, 4));
    }

    @Test
    void theRateIsFlooredAtOneHundredBasisPoints() {
        assertThat(MarketQuote.adjustedRateBp(200, -150)).isEqualTo(100);
        assertThat(MarketQuote.adjustedRateBp(250, -150)).isEqualTo(100);
        assertThat(MarketQuote.adjustedRateBp(251, -150)).isEqualTo(101);
        Bank cheap = new Bank(new BankId("CHEAP"), "Cheap", null, 1_000_000, List.of(4), 120, 130);
        assertThat(MarketQuote.of(cheap, 120, 100_000, 4, Rating.AAA, TODAY).quote().annualRateBp()).isEqualTo(100);
    }

    @Test
    void theTermSurchargeStillApplies() {
        int express = LoanQuote.loanRateBp(MINIBANK, 1000, 12);
        assertThat(MarketQuote.of(MINIBANK, 1000, 100_000, 12, Rating.BBB, TODAY).quote().annualRateBp())
                .isEqualTo(express);
    }

    @Test
    void aMarketLoanIsALoanWithAForecast() {
        Loan loan = take(Rating.BB, 0, false, true, 250_000L);
        assertThat(loan.kind()).isEqualTo(LoanKind.MARKET);
        assertThat(loan.status()).isEqualTo(LoanStatus.PENDING_DISBURSEMENT);
        assertThat(loan.annualRateBp()).isEqualTo(1100);
        MarketForecast f = loan.forecast().orElseThrow();
        assertThat(f.forecastGameDay()).isEqualTo(LocalDate.of(2031, 1, 9));
        assertThat(f.forecast()).isEqualTo(250_000);
        assertThat(f.isJudged()).isFalse();
        assertThat(loan.peekDomainEvents()).singleElement().isInstanceOf(DisbursementRequested.class);
    }

    @Test
    void anExpressLoanHasNoForecast() {
        Loan loan = Loan.take(LoanId.newId(), PLAYER, MINIBANK, LoanQuote.of(MINIBANK, 1000, 100_000, 4), OPEN, NOW);
        assertThat(loan.kind()).isEqualTo(LoanKind.EXPRESS);
        assertThat(loan.forecast()).isEmpty();
        assertThatThrownBy(() -> Loan.restore(loan, LoanKind.MARKET, null))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void refusalsInOrder() {
        assertThatThrownBy(() -> take(Rating.BB, 0, false, true, null)).isInstanceOf(InvalidForecastException.class);
        assertThatThrownBy(() -> take(Rating.BB, 0, false, true, MarketRules.MAX_FORECAST_ABS + 1))
                .isInstanceOf(InvalidForecastException.class);
        assertThatThrownBy(() -> Loan.takeMarket(LoanId.newId(), PLAYER, MINIBANK, quote(Rating.BB, 100_000),
                new BorrowerStanding(false, 0, false), standing(Rating.BB, 0, false, true), 1L, NOW))
                .isInstanceOf(BankLockedException.class);
        assertThatThrownBy(() -> Loan.takeMarket(LoanId.newId(), PLAYER, MINIBANK, quote(Rating.BB, 100_000),
                new BorrowerStanding(true, 0, true), standing(Rating.BB, 0, true, false), 1L, NOW))
                .isInstanceOf(DefaultedException.class);
        assertThatThrownBy(() -> take(Rating.BB, 0, true, false, 1L)).isInstanceOf(ForecastPendingException.class);
        assertThatThrownBy(() -> take(Rating.BB, 0, false, false, 1L)).isInstanceOf(NoResultsYetException.class);
    }

    @Test
    void capacityPerRatingOverAllBanks() {
        assertThat(take(Rating.BB, 400_000, false, true, 1L)).isNotNull(); // 400,000 + 100,000 = 500,000
        assertThatThrownBy(() -> take(Rating.BB, 400_001, false, true, 1L))
                .isInstanceOfSatisfying(MarketCapacityExceededException.class, e -> {
                    assertThat(e.capacity()).isEqualTo(500_000);
                    assertThat(e.outstanding()).isEqualTo(400_001);
                    assertThat(e.code()).isEqualTo("banking.market_capacity_exceeded");
                });
        assertThatThrownBy(() -> take(Rating.C, 0, false, true, 1L))
                .isInstanceOfSatisfying(MarketCapacityExceededException.class,
                        e -> assertThat(e.capacity()).isZero());
    }

    @Test
    void marketLoansIgnoreTheExpressMaximumAndExpressLoansIgnoreMarketOnes() {
        // MINIBANK's express maximum is 2,000,000; a market loan is not counted against it, nor the other way.
        Loan market = take(Rating.AAA, 0, false, true, 1L);
        Loan bigMarket = Loan.takeMarket(LoanId.newId(), PLAYER, MINIBANK,
                MarketQuote.of(MINIBANK, 1000, 2_500_000, 4, Rating.AAA, TODAY),
                new BorrowerStanding(true, 1_999_999, false), standing(Rating.AAA, 0, false, true), 1L, NOW);
        assertThat(bigMarket.principal()).isEqualTo(2_500_000);
        BorrowerStanding express = BorrowerStanding.of(MINIBANK, true, List.of(market, bigMarket));
        assertThat(express.outstandingAtBank()).isZero();
        assertThat(MarketStanding.marketOutstanding(List.of(market, bigMarket)))
                .isEqualTo(market.outstanding() + bigMarket.outstanding());
    }

    @Test
    void aQuoteIgnoresAPendingForecast() {
        standing(Rating.BB, 0, true, true).requireQuotable(100_000);
        assertThatThrownBy(() -> standing(Rating.BB, 0, true, false).requireQuotable(100_000))
                .isInstanceOf(NoResultsYetException.class);
    }

    static Loan take(Rating rating, long outstanding, boolean pending, boolean results, Long forecast) {
        return Loan.takeMarket(LoanId.newId(), PLAYER, MINIBANK, quote(rating, 100_000), OPEN,
                standing(rating, outstanding, pending, results), forecast, NOW);
    }

    static MarketQuote quote(Rating rating, long principal) {
        return MarketQuote.of(MINIBANK, 1000, principal, 4, rating, TODAY);
    }

    static MarketStanding standing(Rating rating, long outstanding, boolean pending, boolean results) {
        return new MarketStanding(rating, outstanding, pending, results);
    }
}
