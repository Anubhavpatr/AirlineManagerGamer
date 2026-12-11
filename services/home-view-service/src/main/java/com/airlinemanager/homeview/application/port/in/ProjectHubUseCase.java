package com.airlinemanager.homeview.application.port.in;

/** Projects Network context hub events into the Home screen's hubs. Idempotent and order-tolerant. */
public interface ProjectHubUseCase {

    /** Shows the hub, unless this event was already processed or a later event of it was applied. */
    ProjectionOutcome hubOpened(HubOpenedFact fact);
}
