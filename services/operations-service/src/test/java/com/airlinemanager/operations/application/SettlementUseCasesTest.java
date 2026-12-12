package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.DayOutcome;
import com.airlinemanager.operations.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.operations.application.port.in.WalletAnswerCommand;
import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.event.DailyResultUnpaid;
import com.airlinemanager.operations.domain.event.DayCreditRequested;
import com.airlinemanager.operations.domain.event.DayDebitRequested;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.ResultStatus;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import com.airlinemanager.operations.domain.model.SettlementRequestIds;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SettlementUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();

    /** Route opened and aircraft assigned Monday 09:00, so the Monday 10:00 departure flies. */
    private void flyingFromMonday(Seats seats, int cabinUnits) {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9));
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, seats, cabinUnits, TWICE_A_WEEK);
    }

    @Test
    void nothingIsDueUntilAGameDayIsComplete() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        assertThat(h.settlement.lastCompleteGameDay()).contains(MONDAY.minusDays(1));
        assertThat(h.settlement.claimDue(null, MONDAY.minusDays(1), 25)).isEmpty();
        assertThat(h.settlement.settleNext(PLAYER, MONDAY.minusDays(1)).kind()).isEqualTo(DayOutcome.Kind.NOTHING_DUE);
    }

    @Test
    void aProfitableDayIsCreditedOnceAndAnnouncedWhenTheWalletConfirms() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofHours(16)); // Tuesday 01:00
        LocalDate lastComplete = h.settlement.lastCompleteGameDay().orElseThrow();
        assertThat(lastComplete).isEqualTo(MONDAY);
        assertThat(h.settlement.claimDue(null, lastComplete, 25)).containsExactly(PLAYER);

        DayOutcome outcome = h.settlement.settleNext(PLAYER, lastComplete);

        assertThat(outcome.kind()).isEqualTo(DayOutcome.Kind.SETTLED);
        assertThat(outcome.netAmount()).isEqualTo(16800);
        assertThat(h.settlement.settleNext(PLAYER, lastComplete).kind()).isEqualTo(DayOutcome.Kind.NOTHING_DUE);
        DailyResult result = h.results.on(PLAYER, MONDAY).orElseThrow();
        assertThat(result.status()).isEqualTo(ResultStatus.PENDING_PAYMENT);
        assertThat(h.events.of(DayCreditRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(16800);
            assertThat(e.requestId()).isEqualTo(SettlementRequestIds.of(PLAYER, MONDAY));
        });

        WalletAnswerCommand credited = h.answer(WalletAnswerCommand.Kind.CREDITED, result.requestId(), PLAYER);
        assertThat(h.walletAnswers.handle(credited)).isEqualTo(HandleWalletAnswerUseCase.Outcome.DAY_SETTLED);
        assertThat(h.walletAnswers.handle(credited)).isEqualTo(HandleWalletAnswerUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.CREDITED, result.requestId(), PLAYER)))
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.NO_CHANGE);
        assertThat(result.status()).isEqualTo(ResultStatus.SETTLED);
        assertThat(h.events.of(DailyResultSettled.class)).singleElement()
                .satisfies(e -> assertThat(e.profit()).isEqualTo(16800));
    }

    @Test
    void aRescheduleMidDayCountsTheDeparturesOfBothSchedules() {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9)); // Monday 09:00
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, WeeklyDepartures.of(List.of(600, 1200)));
        h.advance(Duration.ofHours(6)); // 15:00: the 10:00 departure flew, the 20:00 one will not
        h.unassign(AIRCRAFT, PLAYER, ROUTE);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, WeeklyDepartures.of(List.of(1320)));
        h.advance(Duration.ofHours(10)); // Tuesday 01:00

        h.settleAll(PLAYER);

        DailyResult monday = h.results.on(PLAYER, MONDAY).orElseThrow();
        // two departures of 100 seats, all taken: 2 × 2 × 100 × 130 revenue; 2 × 8,000 flying + 6 × 400 handling
        assertThat(monday.lines()).singleElement().satisfies(line -> {
            assertThat(line.passengers()).isEqualTo(400);
            assertThat(line.revenue()).isEqualTo(52_000);
            assertThat(line.costs()).isEqualTo(18_400);
        });
    }

    @Test
    void aDayWithoutFlightsIsRecordedAsZeroAndSettledAtOnce() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofDays(2)); // Wednesday 09:00: Monday and Tuesday complete
        h.settleAll(PLAYER);

        DailyResult tuesday = h.results.on(PLAYER, MONDAY.plusDays(1)).orElseThrow();
        assertThat(tuesday.lines()).isEmpty();
        assertThat(tuesday.status()).isEqualTo(ResultStatus.SETTLED);
        assertThat(h.events.of(DailyResultSettled.class)).singleElement()
                .satisfies(e -> assertThat(e.gameDay()).isEqualTo(MONDAY.plusDays(1)));
    }

    @Test
    void aRefusedLossIsCarriedIntoTheNextSettledDay() {
        flyingFromMonday(new Seats(1, 0, 0), 1000); // a huge, empty cabin: a loss
        h.advance(Duration.ofHours(16));
        h.settleAll(PLAYER);
        DailyResult monday = h.results.on(PLAYER, MONDAY).orElseThrow();
        long loss = -monday.netAmount();
        assertThat(loss).isPositive();
        assertThat(h.events.of(DayDebitRequested.class)).singleElement().satisfies(e -> assertThat(e.amount()).isEqualTo(loss));

        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBIT_REJECTED, monday.requestId(), PLAYER)))
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.DAY_UNPAID);
        assertThat(monday.status()).isEqualTo(ResultStatus.UNPAID);
        assertThat(h.events.of(DailyResultUnpaid.class)).singleElement().satisfies(e -> assertThat(e.amount()).isEqualTo(loss));
        assertThat(h.cursors.byPlayer.get(PLAYER).carriedLoss()).isEqualTo(loss);

        h.events.clear();
        h.advance(Duration.ofDays(1)); // Tuesday complete: no flights, the carried loss only
        h.settleAll(PLAYER);

        DailyResult tuesday = h.results.on(PLAYER, MONDAY.plusDays(1)).orElseThrow();
        assertThat(tuesday.carriedLoss()).isEqualTo(loss);
        assertThat(tuesday.netAmount()).isEqualTo(-loss);
        assertThat(h.cursors.byPlayer.get(PLAYER).carriedLoss()).isZero();
        assertThat(h.events.of(DayDebitRequested.class)).singleElement().satisfies(e -> assertThat(e.amount()).isEqualTo(loss));
    }

    @Test
    void anIdlePlayerSkipsBeyondTheCatchUpLimitAndSettlesTheLastSevenDays() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofDays(20));
        LocalDate lastComplete = h.settlement.lastCompleteGameDay().orElseThrow();

        DayOutcome first = h.settlement.settleNext(PLAYER, lastComplete);
        assertThat(first.kind()).isEqualTo(DayOutcome.Kind.SKIPPED);
        assertThat(first.to()).isEqualTo(lastComplete.minusDays(7));
        h.settleAll(PLAYER);

        assertThat(h.results.findLatest(PLAYER, 60)).hasSize(7)
                .extracting(DailyResult::gameDay).first().isEqualTo(lastComplete);
        assertThat(h.cursors.byPlayer.get(PLAYER).lastSettledGameDay()).isEqualTo(lastComplete);
    }

    @Test
    void aPlayerLockedElsewhereIsSkippedNotWaitedFor() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofDays(1));
        h.cursors.lockedElsewhere.add(PLAYER);
        assertThat(h.settlement.settleNext(PLAYER, MONDAY).kind()).isEqualTo(DayOutcome.Kind.BUSY);
        assertThat(h.results.byRequest).isEmpty();
    }

    @Test
    void aDayIsNeverSettledTwice() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofDays(1));
        h.settleAll(PLAYER);
        // a stale cursor (as if two instances read it at once) runs into the unique key
        h.cursors.save(new SettlementCursor(PLAYER, MONDAY.minusDays(1), 0));
        assertThatThrownBy(() -> h.settlement.settleNext(PLAYER, MONDAY)).isInstanceOf(IllegalStateException.class);
        assertThat(h.results.findLatest(PLAYER, 60)).hasSize(1);
    }

    @Test
    void answersForOtherPlayersOrUnknownRequestsAreIgnored() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofDays(1));
        h.settleAll(PLAYER);
        RequestId monday = SettlementRequestIds.of(PLAYER, MONDAY);

        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.CREDITED, monday, OTHER_PLAYER)))
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST);
        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBITED, RequestId.newId(), PLAYER)))
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST);
        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBITED, monday, PLAYER)))
                .as("a debit answer to a credit request").isEqualTo(HandleWalletAnswerUseCase.Outcome.NO_CHANGE);
    }

    @Test
    void resultsAreNewestFirstAndBounded() {
        flyingFromMonday(new Seats(100, 0, 0), 100);
        h.advance(Duration.ofDays(3));
        h.settleAll(PLAYER);
        List<DailyResult> latest = h.getResults.latestResults(PLAYER, 2);
        assertThat(latest).extracting(DailyResult::gameDay).containsExactly(MONDAY.plusDays(2), MONDAY.plusDays(1));
        assertThatThrownBy(() -> h.getResults.latestResults(PLAYER, 61))
                .isInstanceOf(com.airlinemanager.domaincore.InvariantViolationException.class);
        assertThatThrownBy(() -> h.getResults.latestResults(PLAYER, 0))
                .isInstanceOf(com.airlinemanager.domaincore.InvariantViolationException.class);
    }
}
