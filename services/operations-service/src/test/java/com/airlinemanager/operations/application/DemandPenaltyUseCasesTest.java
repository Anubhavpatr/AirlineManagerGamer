package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.DemandPenaltyFact;
import com.airlinemanager.operations.application.port.in.ReplicateDemandPenaltyUseCase.Outcome;
import com.airlinemanager.operations.application.service.GetForecastService;
import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 13 brief U-d with in-memory fakes: the demand penalty applies from the next game day, the newer
 * {@code changedAt} of a day wins, a redelivery is a duplicate, and the settlement and the forecast carry fewer
 * passengers.
 */
class DemandPenaltyUseCasesTest {

    /** Monday and Tuesday at 10:00. */
    static final WeeklyDepartures MONDAY_AND_TUESDAY = WeeklyDepartures.of(List.of(600, 1440 + 600));

    private final OperationsHarness h = new OperationsHarness();

    private static Outcome changed(OperationsHarness h, UUID eventId, int penaltyBp, Instant at) {
        return h.replicatePenalty.cargoServicesChanged(new DemandPenaltyFact(eventId, PLAYER, penaltyBp, at));
    }

    private static void flyingFromMonday(OperationsHarness h) {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9)); // Monday 09:00
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(2_000, 0, 0), 2_000, MONDAY_AND_TUESDAY);
    }

    private static ForecastDay tuesday(OperationsHarness h) {
        return new GetForecastService(h.dayCharacteristics, h.daySettlement, h.results, h.loanCharges, h.payrollRates,
                h.clocks, h.clock).forecast(PLAYER).days().get(2);
    }

    @Test
    void thePenaltyAppliesFromTheNextGameDayUntilTheNextChange() {
        assertThat(changed(h, UUID.randomUUID(), 250, h.clock.instant())).isEqualTo(Outcome.INSERTED);
        h.advance(Duration.ofDays(2));
        assertThat(changed(h, UUID.randomUUID(), 0, h.clock.instant())).isEqualTo(Outcome.INSERTED);

        assertThat(penaltyOn(0)).as("the day of the change").isZero();
        assertThat(penaltyOn(1)).isEqualTo(250);
        assertThat(penaltyOn(2)).isEqualTo(250);
        assertThat(penaltyOn(3)).as("the services went back").isZero();
        assertThat(h.dayCharacteristics.of(OTHER_PLAYER, MONDAY.plusDays(1)).effects().demandPenaltyBp()).isZero();
    }

    private int penaltyOn(int dayOffset) {
        return h.dayCharacteristics.of(PLAYER, MONDAY.plusDays(dayOffset)).effects().demandPenaltyBp();
    }

    @Test
    void theNewerChangeOfADayWinsAnOlderOneIsIgnoredAndARedeliveryIsADuplicate() {
        Instant t = h.clock.instant();
        UUID first = UUID.randomUUID();
        assertThat(changed(h, first, 100, t)).isEqualTo(Outcome.INSERTED);
        assertThat(changed(h, first, 100, t)).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(changed(h, UUID.randomUUID(), 300, t.plusSeconds(60))).isEqualTo(Outcome.UPDATED);
        assertThat(changed(h, UUID.randomUUID(), 400, t.plusSeconds(30))).isEqualTo(Outcome.STALE_EVENT);
        assertThat(h.demandPenalties.rows).hasSize(1);
        assertThat(penaltyOn(1)).isEqualTo(300);
    }

    @Test
    void theSettlementAndTheForecastLosePassengersFromTheNextDay() {
        OperationsHarness control = new OperationsHarness();
        flyingFromMonday(h);
        flyingFromMonday(control);
        changed(h, UUID.randomUUID(), 400, h.clock.instant());

        ForecastDay penalisedEstimate = tuesday(h);
        assertThat(penalisedEstimate.turnover()).isPositive().isLessThan(tuesday(control).turnover());

        for (OperationsHarness each : List.of(h, control)) {
            each.advance(Duration.ofHours(16 + 24)); // Wednesday 01:00: Monday and Tuesday complete
            each.settleAll(PLAYER);
        }
        assertThat(revenue(h, 0)).as("Monday is not penalised").isEqualTo(revenue(control, 0));
        long full = revenue(control, 1);
        assertThat(revenue(h, 1)).as("4 % fewer passengers, give or take the floors")
                .isBetween(full * 95 / 100, full * 97 / 100);
    }

    private static long revenue(OperationsHarness h, int dayOffset) {
        return h.results.on(PLAYER, MONDAY.plusDays(dayOffset)).orElseThrow().revenue();
    }
}
