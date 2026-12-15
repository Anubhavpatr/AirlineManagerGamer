package com.airlinemanager.cargo.application;

import com.airlinemanager.cargo.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.cargo.application.port.in.CargoRouteView;
import com.airlinemanager.cargo.application.port.in.CargoServicesView;
import com.airlinemanager.cargo.application.port.in.CargoView;
import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.RouteClosedFact;
import com.airlinemanager.cargo.application.port.in.RouteOpenedFact;
import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.application.port.in.WalletAnswerCommand;
import com.airlinemanager.cargo.domain.event.CargoLossRequested;
import com.airlinemanager.cargo.domain.event.CargoRevenueRequested;
import com.airlinemanager.cargo.domain.event.CargoServicesChanged;
import com.airlinemanager.cargo.domain.exception.CargoNotUnlockedException;
import com.airlinemanager.cargo.domain.exception.CargoRouteNotFoundException;
import com.airlinemanager.cargo.domain.exception.UnknownCargoServiceException;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoDayStatus;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.ServiceSide;
import com.airlinemanager.cargo.domain.model.WalletAnswer;
import com.airlinemanager.cargo.support.CargoHarness;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The cargo use cases on in-memory ports (round 13 brief, Part 1). */
class CargoUseCasesTest {

    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final PlayerId OTHER = PlayerId.of("99999999-2222-3333-4444-555555555555");
    static final RouteId ROUTE = RouteId.of("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    static final AircraftId AIRCRAFT = AircraftId.of("dddddddd-eeee-ffff-0000-111111111111");
    static final LocalDate MONDAY = CargoHarness.MONDAY;

    final CargoHarness h = CargoHarness.started();

    CargoHarness flying() {
        return h.unlock(PLAYER).route(PLAYER, ROUTE, "DXB", "LHR").freighter(PLAYER, ROUTE, AIRCRAFT);
    }

    CargoDay onlyDay() {
        assertThat(h.days.rows).hasSize(1);
        return h.days.rows.values().iterator().next();
    }

    @Test
    void aProfitableDayIsCreditedAndSettled() {
        flying().at(1, "00:00");
        assertThat(h.settle(PLAYER)).isEqualTo(new SettleCargoDaysUseCase.DayOutcome(
                SettleCargoDaysUseCase.DayOutcome.Kind.SETTLED, MONDAY, 56_304, 0, 0));
        CargoDay day = onlyDay();
        assertThat(day.tonnes()).isEqualTo(120);
        assertThat(day.revenue()).isEqualTo(73_080);
        assertThat(day.flightCosts()).isEqualTo(16_776);
        assertThat(h.events.of(CargoRevenueRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(56_304));
        assertThat(h.answer(WalletAnswer.CREDITED, day)).isEqualTo(HandleWalletAnswerUseCase.Outcome.SETTLED);
        assertThat(onlyDay().status()).isEqualTo(CargoDayStatus.SETTLED);
    }

    @Test
    void aLossIsDebitedAndUnpaidWhenRefused() {
        flying();
        h.rates.changeRate(PLAYER, ROUTE.toString(), 1_218L); // twice the reference: nobody ships
        h.at(2, "00:00").settle(PLAYER);
        CargoDay day = onlyDay();
        assertThat(day.net()).isEqualTo(-16_776);
        assertThat(h.events.of(CargoLossRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(16_776));
        assertThat(h.answer(WalletAnswer.DEBIT_REJECTED, day)).isEqualTo(HandleWalletAnswerUseCase.Outcome.UNPAID);
        assertThat(h.answer(WalletAnswer.DEBITED, day)).isEqualTo(HandleWalletAnswerUseCase.Outcome.NO_CHANGE);
        assertThat(onlyDay().status()).isEqualTo(CargoDayStatus.UNPAID);
    }

    @Test
    void aDayWithoutFreightersIsSettledWithoutTheWallet() {
        h.unlock(PLAYER).route(PLAYER, ROUTE, "DXB", "LHR").at(1, "00:00").settle(PLAYER);
        assertThat(onlyDay().status()).isEqualTo(CargoDayStatus.SETTLED);
        assertThat(h.events.published).isEmpty();
    }

    @Test
    void oneDayPerRunAndOlderDaysAreSkipped() {
        flying().at(0, "23:59");
        assertThat(h.settle(PLAYER).kind()).isEqualTo(SettleCargoDaysUseCase.DayOutcome.Kind.NOTHING_DUE);
        h.at(4, "12:00");
        SettleCargoDaysUseCase.DayOutcome outcome = h.settle(PLAYER);
        assertThat(outcome.day()).isEqualTo(MONDAY.plusDays(3));
        assertThat(outcome.skipped()).isEqualTo(3);
        assertThat(h.settle(PLAYER).kind()).isEqualTo(SettleCargoDaysUseCase.DayOutcome.Kind.NOTHING_DUE);
        assertThat(h.days.rows).hasSize(1);
        h.at(5, "00:00").settle(PLAYER);
        assertThat(h.query.results(PLAYER, 14)).extracting(CargoDay::gameDay)
                .containsExactly(MONDAY.plusDays(4), MONDAY.plusDays(3));
        assertThat(h.query.results(PLAYER, 1)).hasSize(1);
    }

    @Test
    void claimsAreDuePlayersOnlyAndABusyCursorIsLeftAlone() {
        flying().at(1, "00:00");
        assertThat(h.settlement.claimDue(null, MONDAY, 25)).containsExactly(PLAYER);
        assertThat(h.settlement.claimDue(PLAYER, MONDAY, 25)).isEmpty();
        assertThatThrownBy(() -> h.settlement.claimDue(null, MONDAY, 26)).isInstanceOf(IllegalArgumentException.class);
        h.cursors.heldElsewhere.add(PLAYER);
        assertThat(h.settle(PLAYER).kind()).isEqualTo(SettleCargoDaysUseCase.DayOutcome.Kind.BUSY);
        assertThat(h.days.rows).isEmpty();
    }

    @Test
    void nothingIsSettledBeforeTheUnlockOrTheClock() {
        h.route(PLAYER, ROUTE, "DXB", "LHR").freighter(PLAYER, ROUTE, AIRCRAFT).at(3, "00:00");
        assertThat(h.settlement.claimDue(null, MONDAY.plusDays(2), 25)).isEmpty();
        assertThat(CargoHarness.notStarted().settlement.lastCompleteGameDay()).isEmpty();
        h.unlock(PLAYER); // on day 3: days 0 to 2 are never settled
        assertThat(h.cursors.rows.get(PLAYER).nextGameDay()).isEqualTo(MONDAY.plusDays(3));
        assertThat(h.settle(PLAYER).kind()).isEqualTo(SettleCargoDaysUseCase.DayOutcome.Kind.NOTHING_DUE);
    }

    @Test
    void aNewRateAndANewSettingCountFromTheNextDay() {
        flying();
        h.rates.changeRate(PLAYER, ROUTE.toString(), 305L);
        h.settings.change(PLAYER, "BONDED_WAREHOUSE", 1);
        h.at(1, "00:00").settle(PLAYER);
        assertThat(onlyDay().revenue()).isEqualTo(73_080);
        assertThat(onlyDay().serviceCost()).isZero();
        h.at(2, "00:00").settle(PLAYER);
        CargoDay second = h.query.results(PLAYER, 1).get(0);
        assertThat(second.revenue()).isEqualTo(120 * 305);
        assertThat(second.serviceCost()).isEqualTo(120);
    }

    @Test
    void aClosedRouteStillEarnsForTheDayItFlew() {
        flying().at(0, "10:00");
        h.freighters.aircraftUnassigned(new AircraftUnassignedFact(UUID.randomUUID(), h.clock.now, AIRCRAFT));
        h.routes.routeClosed(new RouteClosedFact(UUID.randomUUID(), ROUTE, PLAYER));
        assertThat(h.query.cargo(PLAYER).routes()).isEmpty();
        h.at(1, "00:00").settle(PLAYER);
        assertThat(onlyDay().tonnes()).isEqualTo(120);
        h.at(2, "00:00").settle(PLAYER);
        assertThat(h.query.results(PLAYER, 1).get(0).net()).isZero();
    }

    @Test
    void aFlownRouteThatIsNotKnownYetIsReported() {
        h.unlock(PLAYER).freighter(PLAYER, ROUTE, AIRCRAFT).at(1, "00:00");
        assertThat(h.settle(PLAYER).unknownRoutes()).isEqualTo(1);
        assertThat(onlyDay().net()).isZero();
    }

    @Test
    void writesAreRefusedUntilTheUnlockWhateverTheyAsk() {
        h.route(PLAYER, ROUTE, "DXB", "LHR");
        assertThatThrownBy(() -> h.rates.changeRate(PLAYER, "nonsense", null))
                .isInstanceOf(CargoNotUnlockedException.class);
        assertThatThrownBy(() -> h.settings.change(PLAYER, "NO_SUCH_SERVICE", 7))
                .isInstanceOf(CargoNotUnlockedException.class);
        h.unlock(CargoUnlock.service(PLAYER, CargoServiceId.PRIORITY_RAMP, ServiceSide.PREMIUM, "R", h.clock.now));
        assertThatThrownBy(() -> h.settings.change(PLAYER, "PRIORITY_RAMP", 1))
                .isInstanceOf(CargoNotUnlockedException.class);
        assertThat(h.query.cargo(PLAYER).unlocked()).isFalse();
        assertThat(h.query.cargo(PLAYER).routes()).hasSize(1);
        assertThat(h.cursors.rows).isEmpty();
    }

    @Test
    void onlyOwnOpenRoutesAndKnownServicesCanChange() {
        h.unlock(PLAYER).unlock(OTHER).route(PLAYER, ROUTE, "DXB", "LHR");
        for (String id : List.of("nonsense", UUID.randomUUID().toString())) {
            assertThatThrownBy(() -> h.rates.changeRate(PLAYER, id, 700L))
                    .isInstanceOf(CargoRouteNotFoundException.class);
        }
        assertThatThrownBy(() -> h.rates.changeRate(OTHER, ROUTE.toString(), 700L))
                .isInstanceOf(CargoRouteNotFoundException.class);
        h.routes.routeClosed(new RouteClosedFact(UUID.randomUUID(), ROUTE, PLAYER));
        assertThatThrownBy(() -> h.rates.changeRate(PLAYER, ROUTE.toString(), 700L))
                .isInstanceOf(CargoRouteNotFoundException.class);
        assertThatThrownBy(() -> h.settings.change(PLAYER, "priority_ramp", 1))
                .isInstanceOf(UnknownCargoServiceException.class);
    }

    @Test
    void theOverviewShowsTodayAndWhatComesNext() {
        flying().route(PLAYER, new RouteId(UUID.randomUUID()), "AMS", "JFK").at(0, "15:00");
        CargoRouteView changed = h.rates.changeRate(PLAYER, ROUTE.toString(), 700L);
        assertThat(changed.rate()).isEqualTo(609);
        assertThat(changed.nextRate()).isEqualTo(700);
        CargoView cargo = h.query.cargo(PLAYER);
        assertThat(cargo.gameDay()).isEqualTo(MONDAY);
        assertThat(cargo.routes()).extracting(r -> r.from().code()).containsExactly("AMS", "DXB");
        assertThat(cargo.routes().get(1)).isEqualTo(changed);
        assertThat(changed.capacityPerDay()).isEqualTo(60);
        assertThat(changed.freighters()).isEqualTo(1);
        assertThat(changed.rateChangeableAt()).isEqualTo(Instant.parse("2026-12-15T15:00:00Z"));
        assertThat(h.at(1, "15:00").query.cargo(PLAYER).routes().get(1).rateChangeableAt()).isNull();
    }

    @Test
    void theServicesShowTodayAndWhatComesNextAndPublishThePenalty() {
        h.unlock(PLAYER).at(0, "15:00");
        CargoServicesView view = h.settings.change(PLAYER, "BONDED_WAREHOUSE", 1);
        assertThat(view.services()).hasSize(6);
        assertThat(view.passengerDemandPenaltyBp()).isZero();
        assertThat(view.services().get(2).nextSetting()).isEqualTo(1);
        assertThat(view.services().get(2).effectiveFrom()).isEqualTo(MONDAY.plusDays(1));
        assertThat(h.events.of(CargoServicesChanged.class)).hasSize(1);
        h.settings.change(PLAYER, "BONDED_WAREHOUSE", 1);
        h.settings.change(PLAYER, "PRIORITY_RAMP", 1);
        assertThat(h.events.published).hasSize(1);
        CargoServicesView next = h.at(1, "00:00").query.services(PLAYER);
        assertThat(next.passengerDemandPenaltyBp()).isEqualTo(100);
        assertThat(next.coverage()).isEqualTo(540);
        assertThat(next.transit()).isEqualTo(530);
        assertThat(next.services().get(2).nextSetting()).isNull();
        assertThat(next.services().get(2).changeableAt()).isEqualTo(Instant.parse("2026-12-15T15:00:00Z"));
    }

    @Test
    void replicasIgnoreRepeatsAndLateOpenings() {
        UUID eventId = UUID.randomUUID();
        RouteOpenedFact opened = new RouteOpenedFact(eventId, h.clock.now, ROUTE, PLAYER, new Iata("DXB"),
                new Iata("LHR"), CargoHarness.TERMS);
        assertThat(h.routes.routeClosed(new RouteClosedFact(UUID.randomUUID(), ROUTE, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.TOMBSTONE);
        assertThat(h.routes.routeOpened(opened)).isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
        assertThat(h.routes.routeOpened(opened)).isEqualTo(ReplicateRoutesUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.routes.routeClosed(new RouteClosedFact(UUID.randomUUID(), ROUTE, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
        assertThat(h.query.cargo(PLAYER).routes()).isEmpty();
    }

    @Test
    void aRescheduleSplitsTheSegment() {
        flying().at(0, "12:00").freighter(PLAYER, ROUTE, AIRCRAFT);
        assertThat(h.segments.rows).hasSize(2);
        assertThat(h.segments.findOpenByRoute(ROUTE)).hasSize(1);
        assertThat(h.freighters.aircraftUnassigned(new AircraftUnassignedFact(UUID.randomUUID(), h.clock.now,
                new AircraftId(UUID.randomUUID())))).isEqualTo(ReplicateFreightersUseCase.Outcome.NOTHING_OPEN);
        h.at(1, "00:00").settle(PLAYER);
        assertThat(onlyDay().tonnes()).isEqualTo(120); // the 08:00 departure counts once
    }

    @Test
    void answersToOtherRequestsAreIgnored() {
        assertThat(h.wallet.handle(new WalletAnswerCommand(UUID.randomUUID(), WalletAnswer.CREDITED, UUID.randomUUID(),
                PLAYER))).isEqualTo(HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST);
        flying().at(1, "00:00").settle(PLAYER);
        assertThat(h.wallet.handle(new WalletAnswerCommand(UUID.randomUUID(), WalletAnswer.CREDITED,
                onlyDay().requestId(), OTHER))).isEqualTo(HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST);
        assertThat(onlyDay().status()).isEqualTo(CargoDayStatus.PENDING);
    }
}
