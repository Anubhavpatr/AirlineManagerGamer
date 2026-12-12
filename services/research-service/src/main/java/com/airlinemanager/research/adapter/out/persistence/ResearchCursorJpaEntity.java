package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of a {@code research_cursor} row. */
@Entity
@Table(name = "research_cursor")
class ResearchCursorJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "last_credited_game_day")
    private LocalDate lastCreditedGameDay;

    @Transient
    private boolean isNew;

    protected ResearchCursorJpaEntity() {
    }

    static ResearchCursorJpaEntity newRow(UUID playerId, LocalDate lastCreditedGameDay) {
        ResearchCursorJpaEntity e = new ResearchCursorJpaEntity();
        e.playerId = playerId;
        e.lastCreditedGameDay = lastCreditedGameDay;
        e.isNew = true;
        return e;
    }

    void apply(LocalDate lastCreditedGameDay) {
        this.lastCreditedGameDay = lastCreditedGameDay;
    }

    @Override
    public UUID getId() { return playerId; }

    @Override
    public boolean isNew() { return isNew; }

    LocalDate getLastCreditedGameDay() { return lastCreditedGameDay; }
}
