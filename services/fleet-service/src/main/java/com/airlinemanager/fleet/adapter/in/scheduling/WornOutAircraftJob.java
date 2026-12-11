package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.ListAssignedAircraftQuery;
import com.airlinemanager.fleet.application.port.in.UnassignWornOutAircraftUseCase;
import com.airlinemanager.fleet.domain.model.AircraftId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Takes worn-out aircraft (wear at the take-off limit) off their routes, reason {@code worn_out},
 * every {@code app.fleet.worn-out-check-interval}. Pages through assigned aircraft by id; each
 * aircraft in its own transaction.
 */
@Component
public class WornOutAircraftJob {

    static final int PAGE = 200;
    private static final Logger log = LoggerFactory.getLogger(WornOutAircraftJob.class);

    private final ListAssignedAircraftQuery assignedAircraft;
    private final UnassignWornOutAircraftUseCase unassignWornOut;

    WornOutAircraftJob(ListAssignedAircraftQuery assignedAircraft, UnassignWornOutAircraftUseCase unassignWornOut) {
        this.assignedAircraft = assignedAircraft;
        this.unassignWornOut = unassignWornOut;
    }

    @Scheduled(initialDelayString = "${app.fleet.worn-out-check-interval:PT1M}",
            fixedDelayString = "${app.fleet.worn-out-check-interval:PT1M}")
    public void run() {
        int unassigned = 0;
        AircraftId after = null;
        List<AircraftId> page;
        do {
            page = assignedAircraft.assignedAircraft(after, PAGE);
            for (AircraftId id : page) {
                try {
                    if (unassignWornOut.unassignIfWornOut(id)) {
                        unassigned++;
                        log.info("Aircraft {} worn out: unassigned (worn_out)", id);
                    }
                } catch (RuntimeException e) {
                    log.error("Could not check aircraft {} for wear; next run retries", id, e);
                }
            }
            after = page.isEmpty() ? after : page.get(page.size() - 1);
        } while (page.size() == PAGE);
        if (unassigned > 0) {
            log.info("Worn-out check: {} aircraft unassigned", unassigned);
        }
    }
}
