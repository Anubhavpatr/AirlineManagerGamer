package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;

/** {@code PUT /api/operations/services/{serviceId}} (round 11 brief S-d): a setting from the next game day. */
public interface ChangeServiceSettingUseCase {

    /**
     * @throws com.airlinemanager.operations.domain.exception.InvalidServiceSettingException  not in −2..2
     * @throws com.airlinemanager.operations.domain.exception.ServiceSettingLockedException   ±2 without the unlock
     * @throws com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException changed less than a game day ago
     */
    ServiceSettingChange changeSetting(PlayerId playerId, ServiceId serviceId, int setting);
}
