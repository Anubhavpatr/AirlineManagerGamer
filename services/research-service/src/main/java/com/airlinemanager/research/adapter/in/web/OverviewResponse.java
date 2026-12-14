package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.application.port.in.ResearchOverview;
import com.airlinemanager.research.domain.model.ResearchTotals;

import java.util.List;

/**
 * {@code GET /api/research} (frozen contract; {@code totals.characteristicPoints} (round 9) and
 * {@code totals.purchaseDiscountCapBp} (round 11, 0 = none done) are additive).
 */
record OverviewResponse(int labLevel, long dailyBudget, ActiveDto active, TotalsDto totals, List<ItemResponse> items) {

    /** The research waiting for its payment or running; {@code completesAt} null while payment is pending. */
    record ActiveDto(String researchId, String status, String completesAt) {
    }

    record TotalsDto(int auditDiscountPercent, int simulationDiscountPercent, boolean cargoUnlocked,
                     long characteristicPoints, int purchaseDiscountCapBp) {
        static TotalsDto from(ResearchTotals t) {
            return new TotalsDto(t.auditDiscountPercent(), t.simulationDiscountPercent(), t.cargoUnlocked(),
                    t.characteristicPoints(), t.purchaseDiscountCapBp());
        }
    }

    static OverviewResponse from(ResearchOverview o) {
        ActiveDto active = o.active() == null ? null : new ActiveDto(o.active().item().id().value(),
                o.active().status().name(), ItemResponse.iso(o.active().completesAt()));
        return new OverviewResponse(o.labLevel(), o.dailyBudget(), active, TotalsDto.from(o.totals()),
                o.items().stream().map(ItemResponse::from).toList());
    }
}
