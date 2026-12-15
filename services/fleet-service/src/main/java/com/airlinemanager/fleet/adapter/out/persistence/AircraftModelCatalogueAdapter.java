package com.airlinemanager.fleet.adapter.out.persistence;

import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** The catalogue from the {@code aircraft_model} table. Small (a dozen rows), so no cache is needed. */
@Repository
class AircraftModelCatalogueAdapter implements AircraftModelCatalogue {

    private final AircraftModelSpringDataRepository repository;

    AircraftModelCatalogueAdapter(AircraftModelSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<AircraftModel> findAll() {
        return repository.findAllByOrderByPriceAscModelIdAsc().stream().map(AircraftModelCatalogueAdapter::toDomain)
                .toList();
    }

    @Override
    public Optional<AircraftModel> findById(AircraftModelId id) {
        return repository.findById(id.code()).map(AircraftModelCatalogueAdapter::toDomain);
    }

    private static AircraftModel toDomain(AircraftModelJpaEntity e) {
        return new AircraftModel(new AircraftModelId(e.getModelId()), e.getName(), e.getMaker(), e.getRangeKm(),
                e.getCruiseKmh(), new RunwayCategory(e.getCategory()), e.getCabinUnits(), e.getMaxBusiness(),
                e.getMaxFirst(), Money.cash(e.getPrice()), Money.cash(e.getCheckACost()), Money.cash(e.getCheckDCost()),
                e.getUnlockResearchId(), e.getCargoTonnes());
    }
}
