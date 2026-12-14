package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;
import com.airlinemanager.operations.domain.model.ServiceUnlock;

import java.util.Map;
import java.util.Set;

/** {@code service_unlock} (round 11, V6): the replicated {@code SERVICE_UNLOCK} effects. Rows are never updated. */
public interface ServiceUnlocks {

    /** {@code INSERT … ON CONFLICT (player_id, service_id, side) DO NOTHING}; {@code true} when inserted. */
    boolean insertIfAbsent(ServiceUnlock unlock);

    /** Plain read: the unlocked sides of one service (unlocks only grow, so no lock). */
    Set<ServiceSide> sidesOf(PlayerId playerId, ServiceId serviceId);

    /** Plain read: the unlocked sides of every service (services without an unlock are absent). */
    Map<ServiceId, Set<ServiceSide>> all(PlayerId playerId);
}
