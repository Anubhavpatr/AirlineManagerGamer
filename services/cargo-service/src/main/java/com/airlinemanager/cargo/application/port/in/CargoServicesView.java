package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.CargoCharacteristic;
import com.airlinemanager.cargo.domain.model.CargoService;
import com.airlinemanager.cargo.domain.model.CargoServiceCatalogue;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.CargoSettings;
import com.airlinemanager.cargo.domain.model.CargoUnlocks;
import com.airlinemanager.cargo.domain.model.ServiceSide;
import com.airlinemanager.cargo.domain.model.SettingPeriod;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** The six cargo services in catalogue order, with today's characteristics and passenger demand penalty. */
public record CargoServicesView(List<Line> services, int transit, int coverage, int passengerDemandPenaltyBp) {

    /**
     * @param setting       in force today
     * @param nextSetting   from {@code effectiveFrom}; both {@code null} when no change is waiting
     * @param changeableAt  game instant, {@code null} when the service can change now
     */
    public record Line(CargoService service, int setting, Integer nextSetting, LocalDate effectiveFrom,
                       Instant changeableAt, boolean budgetUnlocked, boolean premiumUnlocked) {
    }

    public static CargoServicesView of(CargoServices services, CargoUnlocks unlocks, LocalDate today,
                                       Instant gameNow) {
        CargoSettings settings = services.settingsOn(today);
        List<Line> lines = CargoServiceCatalogue.ALL.stream().map(s -> {
            CargoServiceId id = s.serviceId();
            Optional<SettingPeriod> next = services.newest(id).filter(p -> p.effectiveFrom().isAfter(today));
            return new Line(s, settings.of(id), next.map(SettingPeriod::setting).orElse(null),
                    next.map(SettingPeriod::effectiveFrom).orElse(null),
                    services.changeableAt(id, CargoServices.CHANGE_COOLDOWN, gameNow).orElse(null),
                    unlocks.has(id, ServiceSide.BUDGET), unlocks.has(id, ServiceSide.PREMIUM));
        }).toList();
        return new CargoServicesView(lines, settings.points(CargoCharacteristic.TRANSIT),
                settings.points(CargoCharacteristic.COVERAGE), settings.passengerDemandPenaltyBp());
    }
}
