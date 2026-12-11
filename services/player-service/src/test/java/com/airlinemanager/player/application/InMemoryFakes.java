package com.airlinemanager.player.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.player.application.port.out.PlayerRepository;
import com.airlinemanager.player.application.port.out.ProcessedEvents;
import com.airlinemanager.player.domain.model.Player;
import com.airlinemanager.player.domain.model.PlayerId;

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

    public static class InMemoryPlayerRepository implements PlayerRepository {
        public final Map<PlayerId, Player> players = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public Optional<Player> findById(PlayerId id) {
            return Optional.ofNullable(players.get(id));
        }

        @Override
        public Optional<Player> findByIdForUpdate(PlayerId id) {
            locks.add("update:" + id);
            return findById(id);
        }

        @Override
        public void lockForCreation(PlayerId id) {
            locks.add("create:" + id);
        }

        @Override
        public boolean exists(PlayerId id) {
            return players.containsKey(id);
        }

        @Override
        public Player save(Player player) {
            players.put(player.id(), player);
            return player;
        }
    }

    public static class InMemoryProcessedEvents implements ProcessedEvents {
        public final Set<UUID> processed = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return processed.add(eventId);
        }
    }

    public static class RecordingDomainEventPublisher implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }
    }
}
