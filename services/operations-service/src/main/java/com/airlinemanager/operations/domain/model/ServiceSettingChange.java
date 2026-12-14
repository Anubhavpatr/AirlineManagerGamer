package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.exception.InvalidServiceSettingException;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.exception.ServiceSettingLockedException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/**
 * One row of a service's setting history (round 11 brief S-b, exactly like round 9's {@link SpendingChange}):
 * {@code setting} applies from game day {@code effectiveFrom} until the service's next row. {@code changedAtGame}
 * is the game instant of the change; the service can change again one cooldown (one game day) later. A service
 * with no row is at 0. Changing is free.
 */
public record ServiceSettingChange(PlayerId playerId, ServiceId serviceId, LocalDate effectiveFrom, int setting,
                                   Instant changedAtGame) {

    public static final String INVALID = "operations.invalid_service_setting_change";

    public ServiceSettingChange {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(serviceId, INVALID, "serviceId is required");
        Preconditions.requireNonNull(effectiveFrom, INVALID, "effectiveFrom is required");
        Preconditions.require(ServiceCatalogue.isValidSetting(setting), INVALID, "setting must be -2..2");
        Preconditions.requireNonNull(changedAtGame, INVALID, "changedAtGame is required");
    }

    /**
     * A change of {@code serviceId} to {@code setting} at game instant {@code gameNow}, applying from the next game
     * day. Checked in this order: the range, the lock of ±2, the cooldown.
     *
     * @param newest   the service's newest row (read under its lock), empty for the first change
     * @param unlocked the sides the player has researched for this service
     * @throws InvalidServiceSettingException  {@code setting} is not in −2..2
     * @throws ServiceSettingLockedException   ±2 without the side's unlock
     * @throws ServiceChangeCooldownException  less than {@code cooldown} after the service's newest change
     */
    public static ServiceSettingChange decide(PlayerId playerId, ServiceId serviceId,
                                              Optional<ServiceSettingChange> newest, int setting,
                                              Set<ServiceSide> unlocked, Instant gameNow, Duration cooldown) {
        Preconditions.requireNonNull(serviceId, INVALID, "serviceId is required");
        Preconditions.requireNonNull(unlocked, INVALID, "unlocked is required");
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        if (!ServiceCatalogue.isValidSetting(setting)) {
            throw new InvalidServiceSettingException(String.valueOf(setting));
        }
        if (ServiceCatalogue.isLocked(setting) && !unlocked.contains(ServiceSide.of(setting))) {
            throw new ServiceSettingLockedException(serviceId, ServiceSide.of(setting));
        }
        Optional<Instant> changeableAt = changeableAt(newest, cooldown, gameNow);
        if (changeableAt.isPresent()) {
            throw new ServiceChangeCooldownException(serviceId, changeableAt.get());
        }
        return new ServiceSettingChange(playerId, serviceId, GameCalendar.dayOf(gameNow).plusDays(1), setting, gameNow);
    }

    /** When the service can change again, or empty when it can change now. */
    public static Optional<Instant> changeableAt(Optional<ServiceSettingChange> newest, Duration cooldown,
                                                 Instant gameNow) {
        Preconditions.requireNonNull(cooldown, INVALID, "cooldown is required");
        return newest.map(n -> n.changedAtGame().plus(cooldown)).filter(at -> at.isAfter(gameNow));
    }
}
