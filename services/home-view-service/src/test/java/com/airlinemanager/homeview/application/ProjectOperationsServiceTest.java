package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.DailyResultSettledFact;
import com.airlinemanager.homeview.application.port.in.DailyResultUnpaidFact;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.service.GetHomeOperationsService;
import com.airlinemanager.homeview.application.service.ProjectOperationsService;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Operations daily results → Home (ADR 0023): settled, unpaid, a stale game day ignored, a duplicate
 * event ignored, no block before the first result. Payload values follow the brief's event table.
 */
class ProjectOperationsServiceTest {

    static final Instant T0 = Instant.parse("2026-12-12T04:00:00Z");
    static final LocalDate DAY_1 = LocalDate.parse("2066-09-11");
    static final LocalDate DAY_2 = DAY_1.plusDays(1);

    final InMemoryHomeOperationsRepository rows = new InMemoryHomeOperationsRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectOperationsService service = new ProjectOperationsService(rows, inbox);
    final GetHomeOperationsService query = new GetHomeOperationsService(rows);
    final PlayerId player = new PlayerId(UUID.randomUUID());

    DailyResultSettledFact settled(UUID eventId, LocalDate day, long revenue, long costs, Instant at) {
        return new DailyResultSettledFact(eventId, at, player, day, revenue, costs, revenue - costs);
    }

    DailyResultSettledFact settled(LocalDate day, long revenue, long costs, Instant at) {
        return settled(UUID.randomUUID(), day, revenue, costs, at);
    }

    DailyResultUnpaidFact unpaid(LocalDate day, long amount, Instant at) {
        return new DailyResultUnpaidFact(UUID.randomUUID(), at, player, day, amount);
    }

    HomeOperations current() {
        return query.getOperations(player).orElseThrow();
    }

    @Test
    void nothingUntilTheFirstResult() {
        assertThat(query.getOperations(player)).isEmpty();
    }

    @Test
    void aSettledDayIsShown() {
        assertThat(service.dailyResultSettled(settled(DAY_1, 120_500, 98_250, T0))).isEqualTo(ProjectionOutcome.APPLIED);

        HomeOperations o = current();
        assertThat(o.gameDay()).contains(DAY_1);
        assertThat(o.revenue()).contains(120_500L);
        assertThat(o.costs()).contains(98_250L);
        assertThat(o.profit()).isEqualTo(22_250);
        assertThat(o.isUnpaid()).isFalse();
        assertThat(o.eventAt()).contains(T0);
        assertThat(rows.locks).containsExactly(player);
    }

    @Test
    void anUnpaidDayShowsTheOwedLossAndReplacesAnOlderDay() {
        service.dailyResultSettled(settled(DAY_1, 120_500, 98_250, T0));

        assertThat(service.dailyResultUnpaid(unpaid(DAY_2, 4_100, T0.plusSeconds(60))))
                .isEqualTo(ProjectionOutcome.APPLIED);

        HomeOperations o = current();
        assertThat(o.gameDay()).contains(DAY_2);
        assertThat(o.profit()).isEqualTo(-4_100);
        assertThat(o.isUnpaid()).isTrue();
        assertThat(o.revenue()).isEmpty();
        assertThat(o.costs()).isEmpty();
    }

    @Test
    void aSettledDayAfterAnUnpaidOneClearsTheWarning() {
        service.dailyResultUnpaid(unpaid(DAY_1, 4_100, T0));
        service.dailyResultSettled(settled(DAY_2, 50_000, 40_000, T0.plusSeconds(60)));

        assertThat(current().isUnpaid()).isFalse();
        assertThat(current().profit()).isEqualTo(10_000);
    }

    @Test
    void aResultForAnOlderGameDayOnlyFillsTheSevenDayStrip() {
        service.dailyResultSettled(settled(DAY_2, 50_000, 40_000, T0));

        // Arrives later in real time, but is about an older day (catch-up after a pause): round 9 keeps it in
        // lastSevenDays, the block still shows the newest day.
        assertThat(service.dailyResultSettled(settled(DAY_1, 999, 1, T0.plusSeconds(120))))
                .isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(service.dailyResultUnpaid(unpaid(DAY_1, 7, T0.plusSeconds(180))))
                .isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(current().gameDay()).contains(DAY_2);
        assertThat(current().profit()).isEqualTo(10_000);
        assertThat(current().lastSevenDays()).extracting(d -> d.gameDay(), d -> d.profit())
                .containsExactly(org.assertj.core.groups.Tuple.tuple(DAY_1, -7L),
                        org.assertj.core.groups.Tuple.tuple(DAY_2, 10_000L));
    }

    @Test
    void aResultOlderThanTheStripIsStale() {
        service.dailyResultSettled(settled(DAY_2.plusDays(10), 50_000, 40_000, T0));
        int saves = rows.saves;
        assertThat(service.dailyResultSettled(settled(DAY_1, 999, 1, T0.plusSeconds(120))))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(rows.saves).isEqualTo(saves);
    }

    @Test
    void onTheSameDayAnEarlierEventIsStaleAndALaterOneApplies() {
        service.dailyResultSettled(settled(DAY_1, 50_000, 40_000, T0));

        assertThat(service.dailyResultSettled(settled(DAY_1, 1, 1, T0.minusSeconds(1))))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(service.dailyResultSettled(settled(DAY_1, 60_000, 40_000, T0)))
                .as("equal times apply").isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(current().profit()).isEqualTo(20_000);
    }

    @Test
    void aDuplicateEventIsIgnoredWithoutLocking() {
        UUID eventId = UUID.randomUUID();
        service.dailyResultSettled(settled(eventId, DAY_1, 50_000, 40_000, T0));

        assertThat(service.dailyResultSettled(settled(eventId, DAY_2, 1, 1, T0.plusSeconds(60))))
                .isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);

        assertThat(current().gameDay()).contains(DAY_1);
        assertThat(rows.locks).hasSize(1);
    }

    @Test
    void playersAreKeptApart() {
        service.dailyResultSettled(settled(DAY_1, 50_000, 40_000, T0));

        assertThat(query.getOperations(new PlayerId(UUID.randomUUID()))).isEmpty();
    }
}
