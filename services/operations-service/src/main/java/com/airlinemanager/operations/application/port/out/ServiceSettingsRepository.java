package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;
import com.airlinemanager.operations.domain.model.ServiceSettings;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/** {@code service_setting_history} (round 11, V6): one row per change of one service. */
public interface ServiceSettingsRepository {

    /** The service's newest row under {@code PESSIMISTIC_WRITE}, or empty. */
    Optional<ServiceSettingChange> findNewestForUpdate(PlayerId playerId, ServiceId serviceId);

    /** Advisory xact lock {@code operations.service:<playerId>:<serviceId>}: guards the service's first row. */
    void lockFirstChange(PlayerId playerId, ServiceId serviceId);

    /** Inserts a row; the PK {@code (player_id, service_id, effective_from_game_day)} is the backstop. */
    void insert(ServiceSettingChange change);

    /** Plain read: each service's newest row (services without a row are absent). */
    Map<ServiceId, ServiceSettingChange> findNewest(PlayerId playerId);

    /** Plain read: the settings in force on {@code day} (per service the newest row with {@code effectiveFrom <= day}, else 0). */
    ServiceSettings settingsOn(PlayerId playerId, LocalDate day);
}
