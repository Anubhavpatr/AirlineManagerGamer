package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of a {@code settlement_cursor} row. */
@Entity
@Table(name = "settlement_cursor")
class SettlementCursorJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "last_settled_game_day", nullable = false)
    private LocalDate lastSettledGameDay;

    @Column(name = "carried_loss", nullable = false)
    private long carriedLoss;

    @Transient
    private boolean isNew;

    protected SettlementCursorJpaEntity() {
    }

    static SettlementCursorJpaEntity newRow(UUID playerId) {
        SettlementCursorJpaEntity e = new SettlementCursorJpaEntity();
        e.playerId = playerId;
        e.isNew = true;
        return e;
    }

    void apply(LocalDate lastSettledGameDay, long carriedLoss) {
        this.lastSettledGameDay = lastSettledGameDay;
        this.carriedLoss = carriedLoss;
    }

    @Override
    public UUID getId() { return playerId; }

    @Override
    public boolean isNew() { return isNew; }

    LocalDate getLastSettledGameDay() { return lastSettledGameDay; }
    long getCarriedLoss() { return carriedLoss; }
}
