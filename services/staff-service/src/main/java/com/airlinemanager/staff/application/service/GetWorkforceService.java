package com.airlinemanager.staff.application.service;

import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.TrainingNotFoundException;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Plain reads of the staff read model and of a hiring or (round 12) training request. */
public class GetWorkforceService implements GetWorkforceQuery {

    private final WorkforceRepository workforces;
    private final PlayerTerms terms;

    public GetWorkforceService(WorkforceRepository workforces, PlayerTerms terms) {
        this.workforces = workforces;
        this.terms = terms;
    }

    @Override
    @Transactional(readOnly = true)
    public WorkforceView workforce(PlayerId playerId) {
        PlayerTerms.Terms t = terms.of(playerId);
        return workforces.find(playerId).map(w -> WorkforceView.of(w, t.wages(), t.trainingCosts(), t.perks()))
                .orElseGet(() -> WorkforceView.empty(t.wages(), t.trainingCosts(), t.perks()));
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
