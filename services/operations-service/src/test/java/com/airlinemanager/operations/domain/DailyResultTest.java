package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.event.DailyResultUnpaid;
import com.airlinemanager.operations.domain.event.DayCreditRequested;
import com.airlinemanager.operations.domain.event.DayDebitRequested;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.PaymentOutcome;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.ResultStatus;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import com.airlinemanager.operations.domain.model.SettlementRequestIds;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DailyResultTest {

    private static final List<RouteDayLine> PROFIT = List.of(new RouteDayLine(ROUTE, 200, 1000, 400));
    private static final List<RouteDayLine> LOSS = List.of(new RouteDayLine(ROUTE, 20, 100, 300),
            new RouteDayLine(OTHER_ROUTE, 0, 0, 100));

    @Test
    void aProfitableDayAsksTheWalletForACreditOfTheProfit() {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, PROFIT, 0, NOW);

        assertThat(result.status()).isEqualTo(ResultStatus.PENDING_PAYMENT);
        assertThat(result.profit()).isEqualTo(600);
        assertThat(result.requestId()).isEqualTo(SettlementRequestIds.of(PLAYER, MONDAY));
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DayCreditRequested.class, e -> {
            assertThat(e.amount()).isEqualTo(600);
            assertThat(e.requestId()).isEqualTo(result.requestId());
        });

        assertThat(result.confirmCredit(result.requestId(), NOW)).isEqualTo(PaymentOutcome.SETTLED);
        assertThat(result.status()).isEqualTo(ResultStatus.SETTLED);
        assertThat(result.resolvedAt()).contains(NOW);
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultSettled.class, e -> {
            assertThat(e.revenue()).isEqualTo(1000);
            assertThat(e.costs()).isEqualTo(400);
            assertThat(e.profit()).isEqualTo(600);
            assertThat(e.passengers()).isEqualTo(200);
            assertThat(e.routes()).isEqualTo(1);
        });
        assertThat(result.confirmCredit(result.requestId(), NOW)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(result.confirmDebit(result.requestId(), NOW)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(result.pullDomainEvents()).isEmpty();
    }

    @Test
    void aLossDayAsksForADebitIncludingTheCarriedLoss() {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, LOSS, 50, NOW);

        assertThat(result.profit()).isEqualTo(-300);
        assertThat(result.netAmount()).isEqualTo(-350);
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DayDebitRequested.class,
                e -> assertThat(e.amount()).isEqualTo(350));
        assertThat(result.confirmCredit(result.requestId(), NOW)).as("wrong kind of answer").isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(result.confirmDebit(result.requestId(), NOW)).isEqualTo(PaymentOutcome.SETTLED);
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOf(DailyResultSettled.class);
    }

    @Test
    void aCarriedLossCanTurnAProfitIntoADebit() {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, PROFIT, 700, NOW);
        assertThat(result.profit()).isEqualTo(600);
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DayDebitRequested.class,
                e -> assertThat(e.amount()).isEqualTo(100));
    }

    @Test
    void aRefusedLossMakesTheDayUnpaid() {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, LOSS, 0, NOW);
        result.pullDomainEvents();

        assertThat(result.rejectDebit(result.requestId(), "wallet.insufficient_funds", NOW))
                .isEqualTo(PaymentOutcome.REJECTED);

        assertThat(result.status()).isEqualTo(ResultStatus.UNPAID);
        assertThat(result.unpaidAmount()).isEqualTo(300);
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultUnpaid.class, e -> {
            assertThat(e.amount()).isEqualTo(300);
            assertThat(e.reason()).isEqualTo("wallet.insufficient_funds");
            assertThat(e.gameDay()).isEqualTo(MONDAY);
        });
        assertThat(result.rejectDebit(result.requestId(), "again", NOW)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(result.confirmDebit(result.requestId(), NOW)).isEqualTo(PaymentOutcome.NO_CHANGE);
    }

    @Test
    void anEmptyDayIsSettledAtOnceWithoutAskingTheWallet() {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, List.of(), 0, NOW);
        assertThat(result.status()).isEqualTo(ResultStatus.SETTLED);
        assertThat(result.pullDomainEvents()).singleElement().isInstanceOfSatisfying(DailyResultSettled.class,
                e -> assertThat(e.routes()).isZero());
    }

    @Test
    void anAnswerToAnotherRequestIsRefused() {
        DailyResult result = DailyResult.settle(PLAYER, MONDAY, PROFIT, 0, NOW);
        assertThatThrownBy(() -> result.confirmCredit(RequestId.newId(), NOW))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", DailyResult.REQUEST_MISMATCH);
    }

    @Test
    void oneLinePerRoute() {
        assertThatThrownBy(() -> DailyResult.settle(PLAYER, MONDAY,
                List.of(new RouteDayLine(ROUTE, 1, 1, 1), new RouteDayLine(ROUTE, 1, 1, 1)), 0, NOW))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void requestIdsAreDeterministicVersion5PerPlayerAndDay() {
        RequestId id = SettlementRequestIds.of(PLAYER, MONDAY);
        assertThat(SettlementRequestIds.of(PLAYER, MONDAY)).isEqualTo(id);
        assertThat(id.value().version()).isEqualTo(5);
        assertThat(id.value().variant()).isEqualTo(2);
        assertThat(SettlementRequestIds.of(PLAYER, MONDAY.plusDays(1))).isNotEqualTo(id);
        assertThat(SettlementRequestIds.of(OTHER_PLAYER, MONDAY)).isNotEqualTo(id);
    }
}
