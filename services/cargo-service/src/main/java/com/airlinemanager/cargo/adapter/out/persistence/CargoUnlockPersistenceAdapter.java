package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.CargoUnlocks;
import com.airlinemanager.cargo.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

@Repository
class CargoUnlockPersistenceAdapter implements CargoUnlockRepository {

    private final CargoUnlockSpringDataRepository repository;

    CargoUnlockPersistenceAdapter(CargoUnlockSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(CargoUnlock u) {
        return repository.insertIfAbsent(u.playerId().value(), u.ref(), u.researchId(), u.completedAt()) == 1;
    }

    @Override
    public CargoUnlocks findByPlayer(PlayerId playerId) {
        return new CargoUnlocks(repository.findRefs(playerId.value()));
    }
}
