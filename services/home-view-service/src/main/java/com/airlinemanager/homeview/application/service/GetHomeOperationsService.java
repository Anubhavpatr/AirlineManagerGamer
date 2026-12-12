package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetHomeOperationsQuery;
import com.airlinemanager.homeview.application.port.out.HomeOperationsRepository;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public class GetHomeOperationsService implements GetHomeOperationsQuery {

    private final HomeOperationsRepository operations;

    public GetHomeOperationsService(HomeOperationsRepository operations) {
        this.operations = operations;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<HomeOperations> getOperations(PlayerId playerId) {
        return operations.findById(playerId);
    }
}
