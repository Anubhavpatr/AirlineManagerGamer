package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code payroll_cursor}. Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "payroll_cursor")
class PayrollCursorJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "last_paid_game_day")
    private LocalDate lastPaidGameDay;

    @Column(name = "carried_unpaid", nullable = false)
    private long carriedUnpaid;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PayrollCursorJpaEntity() {
    }

    void apply(LocalDate lastPaidGameDay, long carriedUnpaid, Instant updatedAt) {
        this.lastPaidGameDay = lastPaidGameDay;
        this.carriedUnpaid = carriedUnpaid;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    LocalDate getLastPaidGameDay() { return lastPaidGameDay; }
    long getCarriedUnpaid() { return carriedUnpaid; }
}
