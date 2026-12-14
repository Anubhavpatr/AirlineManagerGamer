package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.RatingView;
import com.airlinemanager.banking.application.port.in.RecordStructuralProfitUseCase.Outcome;
import com.airlinemanager.banking.application.port.in.StructuralProfitFact;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeLoanCommand;
import com.airlinemanager.banking.application.port.in.WalletAnswerCommand;
import com.airlinemanager.banking.domain.event.DisbursementRequested;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.ForecastPendingException;
import com.airlinemanager.banking.domain.exception.InvalidForecastException;
import com.airlinemanager.banking.domain.exception.InvalidTermException;
import com.airlinemanager.banking.domain.exception.MarketCapacityExceededException;
import com.airlinemanager.banking.domain.exception.NoResultsYetException;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.GameClock;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanKind;
import com.airlinemanager.banking.domain.model.LoanQuote;
import com.airlinemanager.banking.domain.model.LoanStatus;
import com.airlinemanager.banking.domain.model.MarketQuote;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.Rating;
import com.airlinemanager.banking.domain.model.WalletAnswer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.airlinemanager.banking.domain.model.BankFixtures.HARBOUR;
import static com.airlinemanager.banking.domain.model.BankFixtures.MINIBANK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round 12 part 2 against in-memory fakes: a market loan taken, refused while one is pending, over capacity, without
 * results; a forecast judged once on its day, judged as missing when a later day arrives first, never twice.
 */
class MarketLoanServicesTest {

    static final PlayerId PLAYER = PlayerId.of("33333333-3333-3333-3333-333333333333");
    static final Instant START = Instant.parse("2026-05-01T10:00:00Z");
    static final Instant GAME_EPOCH = Instant.parse("2031-01-01T00:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2031, 1, 1);
    static final LocalDate FORECAST_DAY = LocalDate.of(2031, 1, 9);

    final List<String> lockLog = new ArrayList<>();
    final InMemoryFakes.Catalogue catalogue = new InMemoryFakes.Catalogue();
    final InMemoryFakes.Unlocked unlocked = new InMemoryFakes.Unlocked();
    final InMemoryFakes.Loans loans = new InMemoryFakes.Loans() {
        @Override
        public void lockPlayer(PlayerId playerId) {
            super.lockPlayer(playerId);
            lockLog.add("player:" + playerId);
        }
    };
    final InMemoryFakes.Ratings ratings = new InMemoryFakes.Ratings(lockLog);
    final InMemoryFakes.Forecasts forecasts = new InMemoryFakes.Forecasts(loans, lockLog);
    final InMemoryFakes.Profits profits = new InMemoryFakes.Profits();
    // Speed 1: the game day stays 2031-01-01 for the whole test.
    final InMemoryFakes.Clocks clocks = new InMemoryFakes.Clocks(new GameClock(GAME_EPOCH, START, 1, START));
    final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    final InMemoryFakes.Events events = new InMemoryFakes.Events();
    final InMemoryFakes.MutableClock clock = new InMemoryFakes.MutableClock(START);

    TakeMarketLoanService take;
    QuoteMarketLoanService quote;
    GetRatingService getRating;
    RecordStructuralProfitService record;
    JudgeForecastsService judge;
    HandleWalletAnswerService answers;
    TakeLoanService takeExpress;

    @BeforeEach
    void setUp() {
        take = new TakeMarketLoanService(catalogue, unlocked, loans, ratings, forecasts, profits, clocks, events, clock);
        quote = new QuoteMarketLoanService(catalogue, unlocked, loans, ratings, profits, clocks, clock);
        getRating = new GetRatingService(ratings, forecasts, loans, clock);
        record = new RecordStructuralProfitService(profits, inbox);
        judge = new JudgeForecastsService(ratings, forecasts, profits, clock);
        answers = new HandleWalletAnswerService(loans, inbox, events, clocks, clock);
        takeExpress = new TakeLoanService(catalogue, unlocked, loans, clocks, events, clock);
    }

    void result(LocalDate day, Long profit) {
        StructuralProfitFact fact = new StructuralProfitFact(UUID.randomUUID(), PLAYER, day, profit);
        record.record(fact);
        judge.judge(PLAYER, day);
    }

    Loan takeMarket(long principal, Long forecast) {
        return take.take(new TakeMarketLoanCommand(PLAYER, MINIBANK.id(), principal, 4, forecast));
    }

    @Test
    void aMarketLoanIsTakenWithTheRatingAndAForecastForTodayPlusEight() {
        result(TODAY.minusDays(1), 50_000L);
        Loan loan = takeMarket(100_000, 260_000L);

        Loan stored = loans.get(loan.id());
        assertThat(stored.kind()).isEqualTo(LoanKind.MARKET);
        int expected = LoanQuote.loanRateBp(MINIBANK, DailyRates.rateBp(MINIBANK, TODAY), 4) + 100; // BB +100
        assertThat(stored.annualRateBp()).isEqualTo(Math.max(100, expected));
        assertThat(stored.forecast().orElseThrow().forecastGameDay()).isEqualTo(FORECAST_DAY);
        assertThat(events.of(DisbursementRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(100_000));
        assertThat(lockLog).containsExactly("player:" + PLAYER, "rating:" + PLAYER);
        RatingView view = getRating.rating(PLAYER);
        assertThat(view.pending()).isNotNull();
        assertThat(view.marketOutstanding()).isEqualTo(stored.total());
        // the same disbursement saga as an express loan
        answers.handle(new WalletAnswerCommand(UUID.randomUUID(), WalletAnswer.CREDITED,
                stored.disburseRequestId(), PLAYER));
        assertThat(loans.get(loan.id()).status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(loans.get(loan.id()).kind()).isEqualTo(LoanKind.MARKET);
    }

    @Test
    void theQuoteMatchesTheLoanAndWritesNothing() {
        result(TODAY.minusDays(3), 1L);
        MarketQuote q = quote.quote(PLAYER, MINIBANK.id(), 100_000, 4);
        assertThat(q.rating()).isEqualTo(Rating.BB);
        assertThat(q.forecastGameDay()).isEqualTo(FORECAST_DAY);
        assertThat(ratings.rows).isEmpty();
        Loan loan = takeMarket(100_000, 1L);
        assertThat(loan.annualRateBp()).isEqualTo(q.quote().annualRateBp());
        assertThat(loan.total()).isEqualTo(q.quote().total());
        // a quote ignores the pending forecast
        assertThat(quote.quote(PLAYER, MINIBANK.id(), 100_000, 4)).isNotNull();
    }

    @Test
    void oneMarketLoanAtATime() {
        result(TODAY, 10_000L);
        takeMarket(100_000, 1L);
        assertThatThrownBy(() -> takeMarket(100_000, 1L)).isInstanceOf(ForecastPendingException.class);
    }

    @Test
    void refusedOverCapacityWithoutResultsAndBadInput() {
        assertThatThrownBy(() -> takeMarket(100_000, 1L)).isInstanceOf(NoResultsYetException.class);
        assertThatThrownBy(() -> quote.quote(PLAYER, MINIBANK.id(), 100_000, 4))
                .isInstanceOf(NoResultsYetException.class);
        profits.insertIfAbsent(PLAYER, TODAY.minusDays(8), 1L); // outside the 7-day window
        assertThatThrownBy(() -> takeMarket(100_000, 1L)).isInstanceOf(NoResultsYetException.class);
        result(TODAY.minusDays(7), 1L);
        assertThatThrownBy(() -> takeMarket(500_001, 1L)).isInstanceOf(MarketCapacityExceededException.class);
        assertThatThrownBy(() -> quote.quote(PLAYER, MINIBANK.id(), 500_001, 4))
                .isInstanceOf(MarketCapacityExceededException.class);
        assertThatThrownBy(() -> takeMarket(100_000, null)).isInstanceOf(InvalidForecastException.class);
        assertThatThrownBy(() -> take.take(new TakeMarketLoanCommand(PLAYER, MINIBANK.id(), 100_000, 5, 1L)))
                .isInstanceOf(InvalidTermException.class);
        assertThatThrownBy(() -> take.take(new TakeMarketLoanCommand(PLAYER, HARBOUR.id(), 100_000, 4, 1L)))
                .isInstanceOf(BankLockedException.class);
        assertThat(loans.rows).isEmpty();
    }

    @Test
    void expressLoansAreUnaffectedByMarketLoans() {
        result(TODAY, 1L);
        takeMarket(400_000, 1L);
        Loan express = takeExpress.take(new TakeLoanCommand(PLAYER, MINIBANK.id(), 2_000_000, 4));
        assertThat(express.kind()).isEqualTo(LoanKind.EXPRESS);
        assertThat(loans.get(express.id()).forecast()).isEmpty();
    }

    @Test
    void aForecastIsJudgedOnItsDayOnce() {
        result(TODAY, 1L);
        Loan loan = takeMarket(100_000, 200_000L);
        result(FORECAST_DAY.minusDays(1), 999_999L); // an earlier day judges nothing
        assertThat(getRating.rating(PLAYER).pending()).isNotNull();

        result(FORECAST_DAY, 210_000L); // met, gap 10,000 of 210,000: +4
        RatingView view = getRating.rating(PLAYER);
        assertThat(view.pending()).isNull();
        assertThat(view.score()).isEqualTo(29);
        assertThat(view.judgements()).singleElement().satisfies(j -> {
            assertThat(j.forecast().loanId()).isEqualTo(loan.id());
            assertThat(j.forecast().actual()).contains(210_000L);
            assertThat(j.forecast().scoreChange()).contains(4);
            assertThat(j.ratingAfter()).isEqualTo(Rating.BB);
        });
        assertThat(lockLog).endsWith("rating:" + PLAYER, "forecasts:" + PLAYER);
        assertThat(loans.get(loan.id()).forecast()).isPresent();

        // a redelivery and a later day change nothing
        assertThat(judge.judge(PLAYER, FORECAST_DAY)).isZero();
        result(FORECAST_DAY.plusDays(1), -1L);
        assertThat(getRating.rating(PLAYER).score()).isEqualTo(29);
        // a new market loan is allowed again
        assertThat(takeMarket(100_000, 1L).kind()).isEqualTo(LoanKind.MARKET);
    }

    @Test
    void aLaterDayArrivingFirstJudgesTheForecastAsMissing() {
        result(TODAY, 1L);
        takeMarket(100_000, 200_000L);
        result(FORECAST_DAY.plusDays(1), 500_000L);
        RatingView view = getRating.rating(PLAYER);
        assertThat(view.score()).isEqualTo(15);
        assertThat(view.rating()).isEqualTo(Rating.B);
        assertThat(view.judgements()).singleElement().satisfies(j -> {
            assertThat(j.forecast().actual()).isEmpty();
            assertThat(j.forecast().scoreChange()).contains(-10);
        });
        // the forecast day's own result, arriving late, does not judge it again
        result(FORECAST_DAY, 200_000L);
        assertThat(getRating.rating(PLAYER).score()).isEqualTo(15);
    }

    @Test
    void theInboxSkipsADuplicateButTheJudgingStillRuns() {
        result(TODAY, 1L);
        takeMarket(100_000, 100_000L);
        StructuralProfitFact fact = new StructuralProfitFact(UUID.randomUUID(), PLAYER, FORECAST_DAY, 100_000L);
        assertThat(record.record(fact)).isEqualTo(Outcome.RECORDED);
        // crash before the judging; the redelivery records nothing and judges once
        assertThat(record.record(fact)).isEqualTo(Outcome.DUPLICATE);
        assertThat(judge.judge(PLAYER, FORECAST_DAY)).isEqualTo(1);
        assertThat(judge.judge(PLAYER, FORECAST_DAY)).isZero();
        assertThat(getRating.rating(PLAYER).score()).isEqualTo(29);
    }

    @Test
    void theFirstResultOfADayIsKeptAndAnEventWithoutProfitRecordsNothing() {
        assertThat(record.record(new StructuralProfitFact(UUID.randomUUID(), PLAYER, TODAY, 5L)))
                .isEqualTo(Outcome.RECORDED);
        assertThat(record.record(new StructuralProfitFact(UUID.randomUUID(), PLAYER, TODAY, 7L)))
                .isEqualTo(Outcome.ALREADY_KNOWN);
        assertThat(profits.find(PLAYER, TODAY)).contains(5L);
        assertThat(record.record(new StructuralProfitFact(UUID.randomUUID(), PLAYER, TODAY.plusDays(1), null)))
                .isEqualTo(Outcome.NO_PROFIT);
        assertThat(profits.find(PLAYER, TODAY.plusDays(1))).isEmpty();
    }

    @Test
    void judgingWithoutADueForecastTakesNoLock() {
        assertThat(judge.judge(PLAYER, TODAY)).isZero();
        assertThat(lockLog).isEmpty();
        assertThat(ratings.rows).isEmpty();
    }

    @Test
    void aNewPlayerSeesBB() {
        RatingView view = getRating.rating(PLAYER);
        assertThat(view.rating()).isEqualTo(Rating.BB);
        assertThat(view.score()).isEqualTo(25);
        assertThat(view.pending()).isNull();
        assertThat(view.judgements()).isEmpty();
        assertThat(ratings.rows).isEmpty();
    }

    @Test
    void aLowerRatingLowersTheCapacity() {
        ratings.rows.put(PLAYER, CreditRating.restore(PLAYER, 12, START)); // B: 250,000
        result(TODAY, 1L);
        assertThatThrownBy(() -> takeMarket(250_001, 1L)).isInstanceOfSatisfying(
                MarketCapacityExceededException.class, e -> assertThat(e.capacity()).isEqualTo(250_000));
        assertThat(takeMarket(200_000, 1L).annualRateBp())
                .isEqualTo(LoanQuote.loanRateBp(MINIBANK, DailyRates.rateBp(MINIBANK, TODAY), 4) + 200);
    }

    @Test
    void aMarketLoanCountsAgainstEveryBank() {
        unlocked.unlock(PLAYER, new BankId("HARBOUR"), "GEN-BANK-1", START);
        result(TODAY, 1L);
        takeMarket(400_000, 100_000L);
        result(FORECAST_DAY, 100_000L);
        assertThatThrownBy(() -> take.take(new TakeMarketLoanCommand(PLAYER, HARBOUR.id(), 100_001, 4, 1L)))
                .isInstanceOf(MarketCapacityExceededException.class);
    }
}
