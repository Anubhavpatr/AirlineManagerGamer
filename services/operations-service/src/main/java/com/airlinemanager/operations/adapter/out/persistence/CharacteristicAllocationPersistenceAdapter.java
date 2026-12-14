package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.CharacteristicAllocations;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/** {@link CharacteristicAllocations} on {@code characteristic_allocation} (round 9, V4). */
@Repository
class CharacteristicAllocationPersistenceAdapter implements CharacteristicAllocations {

    private final CharacteristicAllocationSpringDataRepository repository;

    CharacteristicAllocationPersistenceAdapter(CharacteristicAllocationSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean raise(PlayerId playerId, Characteristic characteristic, int total, Instant allocatedAt) {
        return repository.raise(playerId.value(), characteristic.name(), total, allocatedAt) == 1;
    }

    @Override
    public Map<Characteristic, Integer> totals(PlayerId playerId) {
        Map<Characteristic, Integer> totals = new EnumMap<>(Characteristic.class);
        for (CharacteristicAllocationJpaEntity e : repository.findByPlayer(playerId.value())) {
            Characteristic c = Characteristic.parseOrNull(e.getCharacteristic());
            if (c != null) {
                totals.put(c, e.getTotal());
            }
        }
        return totals;
    }
}
