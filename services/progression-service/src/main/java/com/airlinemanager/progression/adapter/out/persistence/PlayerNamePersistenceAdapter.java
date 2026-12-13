package com.airlinemanager.progression.adapter.out.persistence;

import com.airlinemanager.progression.application.port.out.PlayerNames;
import com.airlinemanager.progression.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
class PlayerNamePersistenceAdapter implements PlayerNames {

    /** The column width of {@code display_name}. */
    static final int MAX_LENGTH = 100;

    private final PlayerNameSpringDataRepository repository;
    private final Clock clock;

    PlayerNamePersistenceAdapter(PlayerNameSpringDataRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public boolean upsert(PlayerId playerId, String displayName, Instant eventAt) {
        String name = displayName.length() > MAX_LENGTH ? displayName.substring(0, MAX_LENGTH) : displayName;
        return repository.upsertIfNewer(playerId.value(), name, eventAt, clock.instant()) == 1;
    }

    @Override
    public Map<PlayerId, String> namesOf(Collection<PlayerId> players) {
        if (players.isEmpty()) {
            return Map.of();
        }
        return repository.findAllById(players.stream().map(PlayerId::value).distinct().toList()).stream()
                .collect(Collectors.toMap(n -> new PlayerId(n.getPlayerId()), PlayerNameJpaEntity::getDisplayName));
    }
}
