package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.LocalDate;

/** A row of {@code fares_history}, owned by {@link RouteMarketJpaEntity}. */
@Embeddable
class FarePeriodEmbeddable {

    @Column(name = "effective_from_game_day", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "economy", nullable = false)
    private long economy;

    @Column(name = "business", nullable = false)
    private long business;

    @Column(name = "first", nullable = false)
    private long first;

    protected FarePeriodEmbeddable() {
    }

    FarePeriodEmbeddable(LocalDate effectiveFrom, long economy, long business, long first) {
        this.effectiveFrom = effectiveFrom;
        this.economy = economy;
        this.business = business;
        this.first = first;
    }

    LocalDate getEffectiveFrom() { return effectiveFrom; }
    long getEconomy() { return economy; }
    long getBusiness() { return business; }
    long getFirst() { return first; }
}
