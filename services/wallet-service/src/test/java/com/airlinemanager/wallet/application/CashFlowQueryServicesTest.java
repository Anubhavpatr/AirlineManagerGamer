package com.airlinemanager.wallet.application;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.application.InMemoryFakes.InMemoryWalletMovementHistory;
import com.airlinemanager.wallet.application.port.in.CashFlowHistoryPage;
import com.airlinemanager.wallet.application.port.in.CashFlowHistoryRequest;
import com.airlinemanager.wallet.application.port.in.CashFlowSummaryRequest;
import com.airlinemanager.wallet.application.service.GetCashFlowHistoryService;
import com.airlinemanager.wallet.application.service.GetCashFlowSummaryService;
import com.airlinemanager.wallet.domain.cashflow.CashFlowCategory;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.MovementOutcome;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.RequestId;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CashFlowQueryServicesTest {

    static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");
    static final PlayerId ME = new PlayerId(UUID.randomUUID());
    static final PlayerId SOMEONE_ELSE = new PlayerId(UUID.randomUUID());

    final InMemoryWalletMovementHistory history = new InMemoryWalletMovementHistory();
    final GetCashFlowHistoryService historyService = new GetCashFlowHistoryService(history);
    final GetCashFlowSummaryService summaryService =
            new GetCashFlowSummaryService(history, Clock.fixed(NOW, ZoneOffset.UTC));

    static WalletMovement movement(Instant at, MovementOutcome outcome, Currency currency, long amount, String reason) {
        return new WalletMovement(new RequestId(UUID.randomUUID()), at, outcome, currency, amount, reason, 1_000,
                outcome == MovementOutcome.DEBIT_REJECTED ? "wallet.insufficient_funds" : null);
    }

    @Test
    void pagesWalkTheWholeHistoryNewestFirstWithoutLossOrRepeatsEvenOnEqualTimes() {
        List<WalletMovement> mine = new ArrayList<>();
        for (int i = 0; i < 23; i++) {
            Instant at = NOW.minusSeconds(i / 4);   // groups of four with the same time
            WalletMovement m = movement(at, i % 2 == 0 ? MovementOutcome.CREDITED : MovementOutcome.DEBITED,
                    Currency.CASH, 100 + i, "flight.revenue");
            mine.add(m);
            history.add(ME, m);
        }
        history.add(ME, movement(NOW, MovementOutcome.CREDITED, Currency.CREDITS, 5, "reward.daily_login"));
        history.add(SOMEONE_ELSE, movement(NOW, MovementOutcome.CREDITED, Currency.CASH, 7, "flight.revenue"));

        List<WalletMovement> seen = new ArrayList<>();
        HistoryCursor before = null;
        int pages = 0;
        do {
            CashFlowHistoryPage page = historyService.history(new CashFlowHistoryRequest(ME, Currency.CASH, 5, before));
            seen.addAll(page.items());
            before = page.nextCursor().orElse(null);
            pages++;
        } while (before != null);

        assertThat(pages).isEqualTo(5);
        assertThat(seen).hasSize(23).containsExactlyInAnyOrderElementsOf(mine);
        assertThat(new HashSet<>(seen)).hasSize(23);
        for (int i = 1; i < seen.size(); i++) {
            assertThat(seen.get(i).occurredAt()).isBeforeOrEqualTo(seen.get(i - 1).occurredAt());
        }
    }

    @Test
    void asksForOneRowMoreThanThePageAndTheLastPageHasNoCursor() {
        for (int i = 0; i < 3; i++) {
            history.add(ME, movement(NOW.minusSeconds(i), MovementOutcome.CREDITED, Currency.CASH, 1, "flight.revenue"));
        }

        CashFlowHistoryPage exact = historyService.history(new CashFlowHistoryRequest(ME, Currency.CASH, 3, null));
        CashFlowHistoryPage shorter = historyService.history(new CashFlowHistoryRequest(ME, Currency.CASH, 2, null));

        assertThat(history.requestedMax).containsExactly(4, 3);
        assertThat(exact.items()).hasSize(3);
        assertThat(exact.nextCursor()).isEmpty();
        assertThat(shorter.items()).hasSize(2);
        assertThat(shorter.nextCursor()).contains(shorter.items().get(1).cursor());
    }

    @Test
    void aPlayerWithoutMovementsOrWalletHasAnEmptyHistory() {
        CashFlowHistoryPage page = historyService.history(new CashFlowHistoryRequest(ME, Currency.CASH, 50, null));

        assertThat(page.items()).isEmpty();
        assertThat(page.nextCursor()).isEmpty();
    }

    @Test
    void theLimitIsOneToOneHundred() {
        assertThat(new CashFlowHistoryRequest(ME, Currency.CASH, 1, null).limit()).isEqualTo(1);
        assertThat(new CashFlowHistoryRequest(ME, Currency.CASH, 100, null).limit()).isEqualTo(100);
        for (int bad : new int[] {0, -1, 101}) {
            assertThatThrownBy(() -> new CashFlowHistoryRequest(ME, Currency.CASH, bad, null))
                    .isInstanceOf(InvariantViolationException.class)
                    .extracting(e -> ((InvariantViolationException) e).code()).isEqualTo("wallet.invalid_limit");
        }
    }

    @Test
    void theSummaryDefaultsToTheLastSevenDaysAndCountsOnlyMovedMoneyInThePeriod() {
        history.add(ME, movement(NOW.minusSeconds(60), MovementOutcome.CREDITED, Currency.CASH, 500, "flight.revenue"));
        history.add(ME, movement(NOW.minusSeconds(120), MovementOutcome.DEBITED, Currency.CASH, 200, "aircraft.check_a"));
        history.add(ME, movement(NOW.minusSeconds(180), MovementOutcome.DEBIT_REJECTED, Currency.CASH, 9_999, "hub.purchase"));
        history.add(ME, movement(NOW.minus(Duration.ofDays(8)), MovementOutcome.CREDITED, Currency.CASH, 1, "flight.revenue"));
        history.add(ME, movement(NOW, MovementOutcome.CREDITED, Currency.CASH, 77, "flight.revenue")); // to is exclusive
        history.add(ME, movement(NOW.minusSeconds(60), MovementOutcome.CREDITED, Currency.CREDITS, 5, "reward.daily_login"));

        CashFlowSummary summary = summaryService.summary(new CashFlowSummaryRequest(ME, Currency.CASH, null, null));

        assertThat(history.requestedPeriods).containsExactly(new CashFlowPeriod(NOW.minus(Duration.ofDays(7)), NOW));
        assertThat(summary.income()).isEqualTo(500);
        assertThat(summary.expenses()).isEqualTo(200);
        assertThat(summary.net()).isEqualTo(300);
        assertThat(summary.byCategory()).filteredOn(c -> c.category() == CashFlowCategory.MAINTENANCE)
                .singleElement().satisfies(c -> assertThat(c.count()).isEqualTo(1));
        assertThat(summary.byCategory()).filteredOn(c -> c.category() == CashFlowCategory.NETWORK)
                .singleElement().satisfies(c -> assertThat(c.count()).isZero());
    }

    @Test
    void aBadRangeFailsBeforeTheDatabaseIsAsked() {
        assertThatThrownBy(() -> summaryService.summary(new CashFlowSummaryRequest(ME, Currency.CASH,
                NOW.minus(Duration.ofDays(40)), NOW)))
                .extracting(e -> ((InvariantViolationException) e).code()).isEqualTo("wallet.range_too_large");
        assertThatThrownBy(() -> summaryService.summary(new CashFlowSummaryRequest(ME, Currency.CASH, NOW, NOW)))
                .extracting(e -> ((InvariantViolationException) e).code()).isEqualTo("wallet.invalid_range");
        assertThat(history.requestedPeriods).isEmpty();
    }
}
