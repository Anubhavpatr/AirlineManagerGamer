package com.airlinemanager.research.application.service;

import com.airlinemanager.research.application.port.in.GetResearchQuery;
import com.airlinemanager.research.application.port.in.ItemView;
import com.airlinemanager.research.application.port.in.ResearchOverview;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.model.DailyBudget;
import com.airlinemanager.research.domain.model.DurationScale;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchProgress;
import com.airlinemanager.research.domain.model.ResearchTotals;
import com.airlinemanager.research.domain.model.ResearchTree;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/** Read side of the tree: plain reads, no locks. A missing profile reads as a fresh one. */
public class GetResearchService implements GetResearchQuery {

    private final PlayerResearchRepository researches;
    private final ResearchCatalogue catalogue;
    private final DailyBudget budget;
    private final DurationScale scale;
    private final Clock clock;

    public GetResearchService(PlayerResearchRepository researches, ResearchCatalogue catalogue, DailyBudget budget,
                              DurationScale scale, Clock clock) {
        this.researches = researches;
        this.catalogue = catalogue;
        this.budget = budget;
        this.scale = scale;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ResearchOverview overview(PlayerId playerId) {
        ResearchTree tree = catalogue.tree();
        PlayerResearch research = load(playerId);
        List<ItemView> items = tree.items().stream().map(i -> view(tree, research, i)).toList();
        ItemView active = research.active().map(p -> view(tree, research, tree.require(p.researchId()))).orElse(null);
        ResearchTotals totals = research.totals(tree);
        return new ResearchOverview(totals.labLevel(), budget.amount(totals.labLevel()), active, totals, items);
    }

    @Override
    @Transactional(readOnly = true)
    public ItemView item(PlayerId playerId, ResearchId researchId) {
        ResearchTree tree = catalogue.tree();
        ResearchItem item = tree.require(researchId);
        return view(tree, load(playerId), item);
    }

    private PlayerResearch load(PlayerId playerId) {
        return researches.find(playerId).orElseGet(() -> PlayerResearch.open(playerId, clock.instant()));
    }

    private ItemView view(ResearchTree tree, PlayerResearch research, ResearchItem item) {
        ResearchProgress p = research.progressOf(item.id()).orElse(null);
        return new ItemView(item, research.statusOf(tree, item), scale.apply(item.duration()),
                p == null ? null : p.startedAt(), p == null ? null : p.completesAt());
    }
}
