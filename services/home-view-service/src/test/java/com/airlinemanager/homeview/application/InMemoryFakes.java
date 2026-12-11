package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory implementations of the output ports, for application tests without Spring. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    public static class InMemoryHomeDashboardRepository implements HomeDashboardRepository {
        public final Map<PlayerId, HomeDashboard> dashboards = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();
        public int saves;

        @Override
        public Optional<HomeDashboard> findById(PlayerId playerId) {
            return Optional.ofNullable(dashboards.get(playerId));
        }

        @Override
        public void lockForProjection(PlayerId playerId) {
            locks.add(playerId.toString());
        }

        @Override
        public HomeDashboard save(HomeDashboard dashboard) {
            saves++;
            dashboards.put(dashboard.playerId(), dashboard);
            return dashboard;
        }
    }

    public static class InMemoryProcessedEvents implements ProcessedEvents {
        public final Set<UUID> processed = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return processed.add(eventId);
        }
    }
}
