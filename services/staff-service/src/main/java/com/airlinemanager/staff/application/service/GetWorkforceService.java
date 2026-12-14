package com.airlinemanager.staff.application.service;

import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.TrainingNotFoundException;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.Wages;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Plain reads of the staff read model and of a hiring or (round 12) training request. */
public class GetWorkforceService implements GetWorkforceQuery {

    private final WorkforceRepository workforces;
    private final Wages wages;
    private final TrainingCosts costs;

    public GetWorkforceService(WorkforceRepository workforces, Wages wages) {
        this(workforces, wages, TrainingCosts.defaults());
    }

    public GetWorkforceService(WorkforceRepository workforces, Wages wages, TrainingCosts costs) {
        this.workforces = workforces;
        this.wages = wages;
        this.costs = costs;
    }

    @Override
    @Transactional(readOnly = true)
    public WorkforceView workforce(PlayerId playerId) {
        return workforces.find(playerId).map(w -> WorkforceView.of(w, wages, costs))
                .orElseGet(() -> WorkforceView.empty(wages, costs));
    }

    @Override
    @Transactional(readOnly = true)
    public HiringRequest hiring(PlayerId playerId, UUID requestId) {
        return workforces.findHiring(playerId, requestId)
                .orElseThrow(() -> new HiringNotFoundException("No hiring " + requestId));
    }

    @Override
    @Transactional(readOnly = true)
    public TrainingRequest training(PlayerId playerId, UUID requestId) {
        return workforces.findTraining(playerId, requestId)
                .orElseThrow(() -> new TrainingNotFoundException("No training " + requestId));
    }
}
