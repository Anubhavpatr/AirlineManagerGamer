package com.airlinemanager.staff.application.service;

import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Wages;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Plain reads of the staff read model and of a hiring request. */
public class GetWorkforceService implements GetWorkforceQuery {

    private final WorkforceRepository workforces;
    private final Wages wages;

    public GetWorkforceService(WorkforceRepository workforces, Wages wages) {
        this.workforces = workforces;
        this.wages = wages;
    }

    @Override
    @Transactional(readOnly = true)
    public WorkforceView workforce(PlayerId playerId) {
        return workforces.find(playerId).map(w -> WorkforceView.of(w, wages)).orElseGet(() -> WorkforceView.empty(wages));
    }

    @Override
    @Transactional(readOnly = true)
    public HiringRequest hiring(PlayerId playerId, UUID requestId) {
        return workforces.findHiring(playerId, requestId)
                .orElseThrow(() -> new HiringNotFoundException("No hiring " + requestId));
    }
}
