package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.domain.model.PassengerService;
import com.airlinemanager.operations.domain.model.ServiceCatalogue;

import java.util.List;

/** One row of {@code GET /api/operations/services/catalogue} (round 11 brief S-d, frozen; static). */
record ServiceCatalogueResponse(String serviceId, String group, String mainCharacteristic, int mainPerStep,
                                String counterCharacteristic, int counterPerStep, int costPerStep) {

    static final List<ServiceCatalogueResponse> ALL = ServiceCatalogue.ALL.stream()
            .map(ServiceCatalogueResponse::from).toList();

    static ServiceCatalogueResponse from(PassengerService s) {
        return new ServiceCatalogueResponse(s.serviceId().name(), s.group().name(), s.main().name(), s.mainPerStep(),
                s.counter().name(), s.counterPerStep(), s.costPerStep());
    }
}
