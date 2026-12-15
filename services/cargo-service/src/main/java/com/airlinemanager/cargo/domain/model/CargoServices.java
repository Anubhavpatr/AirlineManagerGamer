package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.cargo.domain.event.CargoServicesChanged;
import com.airlinemanager.cargo.domain.exception.CargoSettingLockedException;
import com.airlinemanager.cargo.domain.exception.InvalidCargoSettingException;
import com.airlinemanager.cargo.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's cargo services (ADR 0044): the six settings with their history, as one aggregate because the passenger
 * demand penalty is the sum of two of them. A service without a period is at 0. A change is free, applies from the
 * next game day and is followed by the service's own cooldown; it records {@link CargoServicesChanged} only when it
 * changes the next game day's penalty.
 */
public final class CargoServices extends AggregateRoot<PlayerId> {

    public static final String INVALID = "cargo.invalid_services";
    /** Game time between two changes of one service. */
    public static final Duration CHANGE_COOLDOWN = Duration.ofDays(1);

    private final PlayerId playerId;
    private final List<SettingPeriod> history;

    private CargoServices(PlayerId playerId, List<SettingPeriod> history) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.history = new ArrayList<>(history);
        this.history.sort(Comparator.comparing(SettingPeriod::effectiveFrom));
    }

    /** Every service at 0. */
    public static CargoServices neutral(PlayerId playerId) {
        return new CargoServices(playerId, List.of());
    }

    /** Rehydrates from persistence. Records no events. */
    public static CargoServices restore(PlayerId playerId, List<SettingPeriod> history) {
        return new CargoServices(playerId, history);
    }

    /**
     * Sets {@code serviceId} to {@code setting} at game instant {@code gameNow} (real time {@code now}) from the next
     * game day. Checked in this order: the range, the lock of ±2, the cooldown. The newest setting again changes
     * nothing (and starts no cooldown).
     *
     * @param setting the setting, {@code null} when the request had no whole number
     * @return the new period, or empty when nothing changed
     * @throws InvalidCargoSettingException   not in −2..2
     * @throws CargoSettingLockedException    ±2 without the side's research
     * @throws ServiceChangeCooldownException less than {@code cooldown} after the service's newest change
     */
    public Optional<SettingPeriod> change(CargoServiceId serviceId, Integer setting, CargoUnlocks unlocks,
                                          Duration cooldown, Instant gameNow, Instant now) {
        Preconditions.requireNonNull(serviceId, INVALID, "serviceId is required");
        Preconditions.requireNonNull(unlocks, INVALID, "unlocks are required");
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        if (setting == null || !CargoServiceCatalogue.isValidSetting(setting)) {
            throw new InvalidCargoSettingException(setting);
        }
        if (CargoServiceCatalogue.isLocked(setting) && !unlocks.has(serviceId, ServiceSide.of(setting))) {
            throw new CargoSettingLockedException(serviceId, ServiceSide.of(setting));
        }
        if (setting.equals(newest(serviceId).map(SettingPeriod::setting).orElse(0))) {
            return Optional.empty();
        }
        Optional<Instant> changeableAt = changeableAt(serviceId, cooldown, gameNow);
        if (changeableAt.isPresent()) {
            throw new ServiceChangeCooldownException(serviceId, changeableAt.get());
        }
        LocalDate nextDay = GameCalendar.dayOf(gameNow).plusDays(1);
        int penaltyBefore = settingsOn(nextDay).passengerDemandPenaltyBp();
        SettingPeriod period = new SettingPeriod(serviceId, nextDay, setting, gameNow);
        history.add(period);
        int penaltyAfter = settingsOn(nextDay).passengerDemandPenaltyBp();
        if (penaltyAfter != penaltyBefore) {
            registerEvent(new CargoServicesChanged(UUID.randomUUID(), now, playerId, penaltyAfter, now));
        }
        return Optional.of(period);
    }

    /** The settings in force on {@code day}. */
    public CargoSettings settingsOn(LocalDate day) {
        Map<CargoServiceId, Integer> settings = new EnumMap<>(CargoServiceId.class);
        for (SettingPeriod p : history) {
            if (!p.effectiveFrom().isAfter(day)) {
                settings.put(p.serviceId(), p.setting());
            }
        }
        return new CargoSettings(settings);
    }

    /** The service's newest period, if it was ever changed. */
    public Optional<SettingPeriod> newest(CargoServiceId serviceId) {
        return history.stream().filter(p -> p.serviceId() == serviceId).reduce((older, newer) -> newer);
    }

    /** When the service can change again, or empty when it can change now. */
    public Optional<Instant> changeableAt(CargoServiceId serviceId, Duration cooldown, Instant gameNow) {
        return newest(serviceId).map(p -> p.changedAtGame().plus(cooldown)).filter(at -> at.isAfter(gameNow));
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    /** Oldest first. */
    public List<SettingPeriod> history() { return List.copyOf(history); }
}
