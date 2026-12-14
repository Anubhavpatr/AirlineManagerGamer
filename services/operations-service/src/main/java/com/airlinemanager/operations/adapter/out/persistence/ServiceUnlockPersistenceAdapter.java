package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.ServiceUnlocks;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;
import com.airlinemanager.operations.domain.model.ServiceUnlock;
import org.springframework.stereotype.Repository;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** {@link ServiceUnlocks} on {@code service_unlock} (round 11, V6). Unknown ids or sides on read are skipped. */
@Repository
class ServiceUnlockPersistenceAdapter implements ServiceUnlocks {

    private final ServiceUnlockSpringDataRepository repository;

    ServiceUnlockPersistenceAdapter(ServiceUnlockSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(ServiceUnlock u) {
        return repository.insertIfAbsent(u.playerId().value(), u.serviceId().name(), u.side().name(), u.researchId(),
                u.completedAt()) == 1;
    }

    @Override
    public Set<ServiceSide> sidesOf(PlayerId playerId, ServiceId serviceId) {
        return all(playerId).getOrDefault(serviceId, Set.of());
    }

    @Override
    public Map<ServiceId, Set<ServiceSide>> all(PlayerId playerId) {
        Map<ServiceId, Set<ServiceSide>> sides = new EnumMap<>(ServiceId.class);
        for (ServiceUnlockJpaEntity e : repository.findByPlayer(playerId.value())) {
            ServiceId id = ServiceId.parseOrNull(e.getServiceId());
            ServiceSide side = ServiceSide.parseOrNull(e.getSide());
            if (id != null && side != null) {
                sides.computeIfAbsent(id, k -> EnumSet.noneOf(ServiceSide.class)).add(side);
            }
        }
        return sides;
    }
}
