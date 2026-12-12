package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.ResearchTotals;

import java.util.List;

/** {@code GET /api/research}: the player's Lab level, daily budget, active research, totals and the tree. */
public record ResearchOverview(int labLevel, long dailyBudget, ItemView active, ResearchTotals totals,
                               List<ItemView> items) {

    public ResearchOverview {
        items = List.copyOf(items);
    }
}
