package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.ReplicateServiceUnlocksUseCase;
import com.airlinemanager.operations.application.port.in.ServiceUnlockFact;
import com.airlinemanager.operations.application.port.in.ServicesView;
import com.airlinemanager.operations.application.service.ReplicateServiceUnlocksService;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.exception.ServiceSettingLockedException;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;
import com.airlinemanager.operations.domain.model.ServiceUnlock;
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
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round 11 brief S-b to S-d with in-memory fakes ("Tests CI must run", application): a setting change and its
 * settlement the next day, the cooldown, the lock order, {@code SERVICE_UNLOCK} replicated once, the services view.
 */
class ServicesUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();

    /** Route opened and aircraft assigned Monday 09:00 (game = real at speed 1 from Monday 00:00). */
    private void flyingFromMonday() {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9));
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
    }

    private DailyResult settled(int dayOffset) {
        return h.results.on(PLAYER, MONDAY.plusDays(dayOffset)).orElseThrow();
    }

    private ReplicateServiceUnlocksUseCase.Outcome unlock(UUID eventId, ServiceId service, ServiceSide side) {
        return h.replicateUnlocks.researchCompleted(new ServiceUnlockFact(eventId, PLAYER, List.of(
                new ServiceUnlock(PLAYER, service, side, "SRV-" + service + "-" + side, h.clock.instant()))));
    }

    @Test
    void aSettingChangeIsSettledFromTheNextGameDay() {
        flyingFromMonday(); // Monday 09:00
        h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, 1);
        assertThat(h.serviceSettings.locks).containsExactly("row:" + PLAYER + ":LOUNGES",
                "advisory:" + PLAYER + ":LOUNGES", "row:" + PLAYER + ":LOUNGES");
        var today = h.getCharacteristics.characteristics(PLAYER);
        assertThat(today.servicePoints().get(Characteristic.COMFORT)).as("in force from Tuesday").isZero();
        assertThat(today.effects().servicesCostPerPassenger()).isZero();

        h.advance(Duration.ofHours(16 + 48)); // Thursday 01:00: Monday to Wednesday complete
        h.settleAll(PLAYER);
        assertThat(settled(0).costs()).as("Monday at 0").isEqualTo(9_200);
        // Wednesday with LOUNGES +1: 200 passengers × 2 CASH; the aircraft is full either way, revenue unchanged
        assertThat(settled(2).costs()).isEqualTo(9_200 + 200 * 2);
        assertThat(settled(2).revenue()).isEqualTo(26_000);
        var thursday = h.getCharacteristics.characteristics(PLAYER);
        assertThat(thursday.servicePoints()).containsEntry(Characteristic.COMFORT, 14)
                .containsEntry(Characteristic.VALUE_FOR_MONEY, -7);
        assertThat(thursday.effects().servicesCostPerPassenger()).isEqualTo(2);
    }

    @Test
    void aBudgetSettingLowersTheDaysCosts() {
        flyingFromMonday();
        h.changeService.changeSetting(PLAYER, ServiceId.SEAT_PITCH, -1);
        h.advance(Duration.ofHours(16 + 48));
        h.settleAll(PLAYER);
        assertThat(settled(2).costs()).isEqualTo(9_200 - 200 * 2);
    }

    @Test
    void aServiceChangesOncePerGameDayAndOthersStayFree() {
        flyingFromMonday();
        h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, 1);
        assertThatThrownBy(() -> h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, -1))
                .isInstanceOfSatisfying(ServiceChangeCooldownException.class, e -> assertThat(e.changeableAt())
                        .isEqualTo(Instant.parse("2026-12-15T09:00:00Z")));
        h.changeService.changeSetting(PLAYER, ServiceId.DESKS, -1); // another service: its own cooldown
        h.advance(Duration.ofDays(1));
        h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, -1); // a game day later: allowed
        assertThat(h.serviceSettings.rows).hasSize(3);
    }

    @Test
    void theServicesViewShowsTodayThePendingChangeAndTheCooldown() {
        flyingFromMonday();
        ServicesView fresh = h.getServices.services(PLAYER);
        assertThat(fresh.gameDay()).isEqualTo(MONDAY);
        assertThat(fresh.services()).hasSize(12).allSatisfy(l -> {
            assertThat(l.setting()).isZero();
            assertThat(l.nextSetting()).isNull();
            assertThat(l.changeableAt()).isNull();
        });

        h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, 1);
        ServicesView.Line lounges = h.getServices.services(PLAYER).services().get(1);
        assertThat(lounges.serviceId()).isEqualTo(ServiceId.LOUNGES);
        assertThat(lounges.setting()).isZero();
        assertThat(lounges.nextSetting()).isEqualTo(1);
        assertThat(lounges.effectiveFrom()).isEqualTo(MONDAY.plusDays(1));
        assertThat(lounges.changeableAt()).isEqualTo(Instant.parse("2026-12-15T09:00:00Z"));

        h.advance(Duration.ofDays(1)); // Tuesday 09:00
        ServicesView tuesday = h.getServices.services(PLAYER);
        assertThat(tuesday.services().get(1).setting()).isEqualTo(1);
        assertThat(tuesday.services().get(1).nextSetting()).isNull();
        assertThat(tuesday.services().get(1).effectiveFrom()).isNull();
        assertThat(tuesday.services().get(1).changeableAt()).isNull();
        assertThat(tuesday.points()).containsEntry(Characteristic.COMFORT, 14);
        assertThat(tuesday.costPerPassenger()).isEqualTo(2);
    }

    @Test
    void plusTwoNeedsTheReplicatedUnlock() {
        flyingFromMonday();
        assertThatThrownBy(() -> h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, 2))
                .isInstanceOf(ServiceSettingLockedException.class);
        assertThat(h.serviceSettings.rows).isEmpty();

        UUID event = UUID.randomUUID();
        assertThat(unlock(event, ServiceId.LOUNGES, ServiceSide.PREMIUM))
                .isEqualTo(ReplicateServiceUnlocksUseCase.Outcome.APPLIED);
        assertThat(unlock(event, ServiceId.LOUNGES, ServiceSide.PREMIUM)).as("redelivery")
                .isEqualTo(ReplicateServiceUnlocksUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(unlock(UUID.randomUUID(), ServiceId.LOUNGES, ServiceSide.PREMIUM)).as("another event, same unlock")
                .isEqualTo(ReplicateServiceUnlocksUseCase.Outcome.NO_CHANGE);
        assertThat(h.serviceUnlocks.rows).hasSize(1);

        ServicesView.Line lounges = h.getServices.services(PLAYER).services().get(1);
        assertThat(lounges.premiumUnlocked()).isTrue();
        assertThat(lounges.budgetUnlocked()).isFalse();
        assertThatThrownBy(() -> h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, -2))
                .isInstanceOf(ServiceSettingLockedException.class);
        assertThat(h.changeService.changeSetting(PLAYER, ServiceId.LOUNGES, 2).setting()).isEqualTo(2);
        assertThatThrownBy(() -> h.changeService.changeSetting(OTHER_PLAYER, ServiceId.LOUNGES, 2))
                .as("another player's unlock").isInstanceOf(ServiceSettingLockedException.class);
    }

    @Test
    void theUnlockInboxKeyDiffersFromTheEventId() {
        UUID event = UUID.randomUUID();
        assertThat(ReplicateServiceUnlocksService.inboxKey(event)).isNotEqualTo(event)
                .isEqualTo(ReplicateServiceUnlocksService.inboxKey(event));
        // a study discount of the same event is applied independently
        assertThat(unlock(event, ServiceId.CLUB, ServiceSide.BUDGET)).isEqualTo(ReplicateServiceUnlocksUseCase.Outcome.APPLIED);
        assertThat(h.inbox.markProcessed(event)).isTrue();
    }
}
