package com.airlinemanager.cargo.domain;

import com.airlinemanager.cargo.domain.event.CargoServicesChanged;
import com.airlinemanager.cargo.domain.exception.CargoSettingLockedException;
import com.airlinemanager.cargo.domain.exception.InvalidCargoSettingException;
import com.airlinemanager.cargo.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.cargo.domain.model.CargoCharacteristic;
import com.airlinemanager.cargo.domain.model.CargoService;
import com.airlinemanager.cargo.domain.model.CargoServiceCatalogue;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.CargoSettings;
import com.airlinemanager.cargo.domain.model.CargoUnlocks;
import com.airlinemanager.cargo.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.airlinemanager.cargo.domain.model.CargoServiceId.BONDED_WAREHOUSE;
import static com.airlinemanager.cargo.domain.model.CargoServiceId.NIGHT_FREIGHTER_SLOTS;
import static com.airlinemanager.cargo.domain.model.CargoServiceId.PRIORITY_RAMP;

/** Round 13 brief C-c: the catalogue, the settings with their locks and cooldown, the points and the penalty. */
class CargoServicesTest {

    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final Instant GAME_NOW = Instant.parse("2026-12-14T15:00:00Z");
    static final Instant NOW = Instant.parse("2026-12-20T09:00:00Z");
    static final LocalDate TODAY = LocalDate.parse("2026-12-14");
    static final Duration DAY = CargoServices.CHANGE_COOLDOWN;

    final CargoServices services = CargoServices.neutral(PLAYER);

    static CargoUnlocks unlocked(String... refs) {
        return new CargoUnlocks(Set.of(refs));
    }

    static CargoSettings all(int setting) {
        Map<CargoServiceId, Integer> map = new EnumMap<>(CargoServiceId.class);
        for (CargoServiceId id : CargoServiceId.values()) {
            map.put(id, setting);
        }
        return new CargoSettings(map);
    }

    @Test
    void theCatalogueHasTheSixServicesInOrder() {
        assertThat(CargoServiceCatalogue.ALL).extracting(CargoService::serviceId)
                .containsExactly(CargoServiceId.values());
        assertThat(CargoServiceCatalogue.ALL).extracting(CargoService::pointsPerStep)
                .containsExactly(30, 25, 40, 30, 25, 40);
        assertThat(CargoServiceCatalogue.ALL).extracting(CargoService::passengerDemandPerStepBp)
                .containsExactly(0, 0, 100, 0, 0, 100);
    }

    @Test
    void pointsPenaltyAndCostOfTheSettings() {
        assertThat(CargoSettings.NEUTRAL.points(CargoCharacteristic.TRANSIT)).isEqualTo(500);
        assertThat(all(2).points(CargoCharacteristic.TRANSIT)).isEqualTo(690);
        assertThat(all(2).points(CargoCharacteristic.COVERAGE)).isEqualTo(690);
        assertThat(all(-2).points(CargoCharacteristic.TRANSIT)).isEqualTo(310);
        assertThat(all(2).passengerDemandPenaltyBp()).isEqualTo(400);
        assertThat(all(-2).passengerDemandPenaltyBp()).isZero();
        assertThat(new CargoSettings(Map.of(BONDED_WAREHOUSE, 2, NIGHT_FREIGHTER_SLOTS, -2))
                .passengerDemandPenaltyBp()).isEqualTo(200);
        assertThat(all(2).costPerTonne()).isEqualTo(12);
        assertThat(all(-1).costPerTonne()).isZero();
    }

    @Test
    void aChangeAppliesFromTheNextGameDay() {
        assertThat(services.change(PRIORITY_RAMP, 1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW)).isPresent();
        assertThat(services.settingsOn(TODAY).of(PRIORITY_RAMP)).isZero();
        assertThat(services.settingsOn(TODAY.plusDays(1)).of(PRIORITY_RAMP)).isEqualTo(1);
        assertThat(services.pullDomainEvents()).isEmpty(); // the penalty did not change
    }

    @Test
    void theSecondChangeWaitsOneGameDayPerService() {
        services.change(PRIORITY_RAMP, 1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW);
        assertThat(services.change(PRIORITY_RAMP, 1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW)).isEmpty();
        assertThatThrownBy(() -> services.change(PRIORITY_RAMP, 0, CargoUnlocks.NONE, DAY,
                GAME_NOW.plus(DAY).minusSeconds(1), NOW))
                .isInstanceOfSatisfying(ServiceChangeCooldownException.class,
                        e -> assertThat(e.changeableAt()).isEqualTo(GAME_NOW.plus(DAY)));
        assertThat(services.change(CargoServiceId.RATE_DESK, -1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW)).isPresent();
        assertThat(services.change(PRIORITY_RAMP, 0, CargoUnlocks.NONE, DAY, GAME_NOW.plus(DAY), NOW)).isPresent();
        assertThat(services.history()).hasSize(3);
    }

    @Test
    void theEndsNeedTheirOwnResearch() {
        assertThatThrownBy(() -> services.change(PRIORITY_RAMP, 2, unlocked("PRIORITY_RAMP:BUDGET",
                "COLD_CHAIN:PREMIUM"), DAY, GAME_NOW, NOW)).isInstanceOf(CargoSettingLockedException.class);
        assertThatThrownBy(() -> services.change(PRIORITY_RAMP, -2, unlocked("PRIORITY_RAMP:PREMIUM"), DAY, GAME_NOW,
                NOW)).isInstanceOf(CargoSettingLockedException.class);
        assertThat(services.change(PRIORITY_RAMP, 2, unlocked("PRIORITY_RAMP:PREMIUM"), DAY, GAME_NOW, NOW))
                .isPresent();
        assertThat(services.change(BONDED_WAREHOUSE, -2, unlocked("BONDED_WAREHOUSE:BUDGET"), DAY, GAME_NOW, NOW))
                .isPresent();
    }

    @Test
    void aSettingIsAWholeNumberFromMinusTwoToTwo() {
        for (Integer bad : Arrays.asList(null, -3, 3)) {
            assertThatThrownBy(() -> services.change(PRIORITY_RAMP, bad, CargoUnlocks.NONE, DAY, GAME_NOW, NOW))
                    .isInstanceOf(InvalidCargoSettingException.class);
        }
    }

    @Test
    void onlyAChangedPenaltyIsPublished() {
        services.change(BONDED_WAREHOUSE, 1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW);
        assertThat(services.pullDomainEvents()).singleElement().isInstanceOfSatisfying(CargoServicesChanged.class,
                e -> {
                    assertThat(e.passengerDemandPenaltyBp()).isEqualTo(100);
                    assertThat(e.changedAt()).isEqualTo(NOW);
                });
        services.change(NIGHT_FREIGHTER_SLOTS, 1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW);
        assertThat(services.pullDomainEvents()).singleElement().isInstanceOfSatisfying(CargoServicesChanged.class,
                e -> assertThat(e.passengerDemandPenaltyBp()).isEqualTo(200));
        // from 0 to -1 costs passengers nothing either way
        CargoServices other = CargoServices.neutral(PLAYER);
        other.change(BONDED_WAREHOUSE, -1, CargoUnlocks.NONE, DAY, GAME_NOW, NOW);
        assertThat(other.pullDomainEvents()).isEmpty();
        services.change(BONDED_WAREHOUSE, 0, CargoUnlocks.NONE, DAY, GAME_NOW.plus(DAY), NOW);
        assertThat(services.pullDomainEvents()).singleElement().isInstanceOfSatisfying(CargoServicesChanged.class,
                e -> assertThat(e.passengerDemandPenaltyBp()).isEqualTo(100));
    }
}
