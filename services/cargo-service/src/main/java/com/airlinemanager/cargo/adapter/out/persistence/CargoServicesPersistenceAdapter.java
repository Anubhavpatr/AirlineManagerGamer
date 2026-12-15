package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.application.port.out.CargoServicesRepository;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.SettingPeriod;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Maps {@link CargoServices} to {@code cargo_services} and {@code cargo_service_setting}. Lock sites (ADR 0019): the
 * player's row ({@code PESSIMISTIC_WRITE}); while there is none, the advisory xact lock
 * {@code cargo.services:<playerId>}, then the row. Settings are written only under the row lock.
 */
@Repository
class CargoServicesPersistenceAdapter implements CargoServicesRepository {

    static final String LOCK_NAMESPACE = "cargo.services";

    private final CargoServicesSpringDataRepository rows;
    private final CargoServiceSettingSpringDataRepository settings;
    private final EntityManager entityManager;
    private final Clock clock;

    CargoServicesPersistenceAdapter(CargoServicesSpringDataRepository rows,
                                    CargoServiceSettingSpringDataRepository settings, EntityManager entityManager,
                                    Clock clock) {
        this.rows = rows;
        this.settings = settings;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public Optional<CargoServices> find(PlayerId playerId) {
        List<SettingPeriod> history = history(playerId);
        return history.isEmpty() ? Optional.empty() : Optional.of(CargoServices.restore(playerId, history));
    }

    @Override
    public CargoServices findOrCreateForUpdate(PlayerId playerId) {
        if (rows.findForUpdate(playerId.value()).isEmpty()) {
            AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
            if (rows.findForUpdate(playerId.value()).isEmpty()) {
                entityManager.persist(new CargoServicesJpaEntity(playerId.value(), clock.instant()));
                entityManager.flush();
            }
        }
        return CargoServices.restore(playerId, history(playerId)); // read under the row lock
    }

    @Override
    public void save(CargoServices services) {
        rows.findById(services.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No cargo_services " + services.playerId()))
                .touch(clock.instant());
        for (SettingPeriod p : services.history()) {
            CargoServiceSettingJpaEntity.Key key = new CargoServiceSettingJpaEntity.Key(services.playerId().value(),
                    p.serviceId().name(), p.effectiveFrom());
            if (entityManager.find(CargoServiceSettingJpaEntity.class, key) == null) {
                entityManager.persist(new CargoServiceSettingJpaEntity(key, p.setting(), p.changedAtGame()));
            }
        }
        entityManager.flush();
    }

    private List<SettingPeriod> history(PlayerId playerId) {
        return settings.findByPlayerId(playerId.value()).stream()
                .map(s -> new SettingPeriod(CargoServiceId.valueOf(s.getServiceId()), s.getEffectiveFrom(),
                        s.getSetting(), s.getChangedAtGame())).toList();
    }
}
