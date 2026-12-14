package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.ChangeServiceSettingUseCase;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.ServiceSettingsRepository;
import com.airlinemanager.operations.application.port.out.ServiceUnlocks;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;
import com.airlinemanager.operations.domain.model.ServiceSide;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * Changes one service's setting from the next game day (round 11 brief S-b and S-d, exactly like
 * {@link ChangeSpendingLevelService}). Free; one change per service and game day.
 *
 * <p>Lock order (one aggregate: the service's history): the service's newest {@code service_setting_history} row
 * {@code PESSIMISTIC_WRITE}; when it has none, the advisory xact lock {@code operations.service:<playerId>:<serviceId>}
 * and a second read, so two first changes never both pass the cooldown check. The unlocks are read without a lock
 * (they are never taken back). The new row's PK {@code (player_id, service_id, effective_from_game_day)} is the
 * backstop. No remote call.
 */
public class ChangeServiceSettingService implements ChangeServiceSettingUseCase {

    private final ServiceSettingsRepository settings;
    private final ServiceUnlocks unlocks;
    private final GameClockRepository clocks;
    private final Duration cooldown;
    private final Clock clock;

    public ChangeServiceSettingService(ServiceSettingsRepository settings, ServiceUnlocks unlocks,
                                       GameClockRepository clocks, Duration cooldown, Clock clock) {
        this.settings = settings;
        this.unlocks = unlocks;
        this.clocks = clocks;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ServiceSettingChange changeSetting(PlayerId playerId, ServiceId serviceId, int setting) {
        Instant gameNow = clocks.current().gameTimeAt(clock.instant());
        Optional<ServiceSettingChange> newest = settings.findNewestForUpdate(playerId, serviceId);
        if (newest.isEmpty()) {
            settings.lockFirstChange(playerId, serviceId);
            newest = settings.findNewestForUpdate(playerId, serviceId);
        }
        Set<ServiceSide> unlocked = unlocks.sidesOf(playerId, serviceId);
        ServiceSettingChange change = ServiceSettingChange.decide(playerId, serviceId, newest, setting, unlocked, gameNow,
                cooldown);
        settings.insert(change);
        return change;
    }
}
