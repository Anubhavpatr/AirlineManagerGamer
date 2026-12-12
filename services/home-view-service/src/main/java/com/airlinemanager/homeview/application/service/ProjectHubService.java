package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.HubOpenedFact;
import com.airlinemanager.homeview.application.port.in.ProjectHubUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.out.HomeHubRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.HubProjection;
import org.springframework.transaction.annotation.Transactional;

/** Inbox check first (duplicates never lock), then lock the hub, load or start unknown, apply, save. */
public class ProjectHubService implements ProjectHubUseCase {

    private final HomeHubRepository hubs;
    private final ProcessedEvents processedEvents;

    public ProjectHubService(HomeHubRepository hubs, ProcessedEvents processedEvents) {
        this.hubs = hubs;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public ProjectionOutcome hubOpened(HubOpenedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return ProjectionOutcome.DUPLICATE_EVENT;
        }
        HubId hubId = f.hub().id();
        hubs.lockForProjection(hubId);
        HubProjection hub = hubs.findById(hubId).orElseGet(() -> HubProjection.unknown(hubId));
        if (!hub.hubOpened(f.hub(), f.occurredAt())) {
            return ProjectionOutcome.STALE_EVENT;
        }
        hubs.save(hub);
        return ProjectionOutcome.APPLIED;
    }
}
