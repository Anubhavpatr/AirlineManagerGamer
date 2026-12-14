package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.ServiceSettingsRepository;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * {@link ServiceSettingsRepository} on {@code service_setting_history} (round 11, V6). Rows of a service id the
 * catalogue no longer knows are skipped on read.
 */
@Repository
class ServiceSettingPersistenceAdapter implements ServiceSettingsRepository {

    static final String LOCK_NAMESPACE = "operations.service";
    private static final PageRequest FIRST = PageRequest.of(0, 1);

    private final ServiceSettingSpringDataRepository repository;
    private final EntityManager entityManager;

    ServiceSettingPersistenceAdapter(ServiceSettingSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<ServiceSettingChange> findNewestForUpdate(PlayerId playerId, ServiceId serviceId) {
        return repository.findNewestForUpdate(playerId.value(), serviceId.name(), FIRST).stream().findFirst()
                .map(ServiceSettingPersistenceAdapter::toDomain);
    }

    @Override
    public void lockFirstChange(PlayerId playerId, ServiceId serviceId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(LOCK_NAMESPACE, playerId + ":" + serviceId.name()));
    }

    /** {@code persist} + {@code flush}: a second row for the same day must fail on the PK, not update. */
    @Override
    public void insert(ServiceSettingChange c) {
        entityManager.persist(new ServiceSettingJpaEntity(c.playerId().value(), c.serviceId().name(), c.effectiveFrom(),
                c.setting(), c.changedAtGame()));
        entityManager.flush();
    }

    @Override
    public Map<ServiceId, ServiceSettingChange> findNewest(PlayerId playerId) {
        Map<ServiceId, ServiceSettingChange> newest = new EnumMap<>(ServiceId.class);
        for (ServiceSettingJpaEntity e : repository.findNewestPerService(playerId.value())) {
            ServiceId id = ServiceId.parseOrNull(e.getServiceId());
            if (id != null) {
                newest.put(id, toDomain(e));
            }
        }
        return newest;
    }

    @Override
    public ServiceSettings settingsOn(PlayerId playerId, LocalDate day) {
        Map<ServiceId, Integer> settings = new EnumMap<>(ServiceId.class);
        for (ServiceSettingJpaEntity e : repository.findInForceOn(playerId.value(), day)) {
            ServiceId id = ServiceId.parseOrNull(e.getServiceId());
            if (id != null) {
                settings.put(id, e.getSetting());
            }
        }
        return new ServiceSettings(settings);
    }

    private static ServiceSettingChange toDomain(ServiceSettingJpaEntity e) {
        return new ServiceSettingChange(new PlayerId(e.getPlayerId()), ServiceId.valueOf(e.getServiceId()),
                e.getEffectiveFrom(), e.getSetting(), e.getChangedAtGame());
    }
}
