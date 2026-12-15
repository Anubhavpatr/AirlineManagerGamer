package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.research.domain.exception.ResearchNotFoundException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The research tree (reference data seeded in V1, ADR 0026) and its one rule: an item is unlocked
 * when every prerequisite is DONE and, if it has a {@link GeneralRequirement} {@code {level, count}},
 * at least {@code count} non-bonus GENERAL items of {@code level} are DONE. The brief's rules are
 * data: level {@code n+1} items need {@code {n, 3}}; levels of one kind form a chain; a bonus lists
 * every other item of its level; an aircraft lists the previous model of its branch and needs
 * {@code {2|3|4, 1}} for runway category 8, 9, 10.
 */
public final class ResearchTree {

    public static final String INVALID = "research.invalid_tree";

    private final Map<ResearchId, ResearchItem> items;
    private final List<ResearchItem> ordered;

    public ResearchTree(Collection<ResearchItem> items) {
        Preconditions.requireNonNull(items, INVALID, "items are required");
        Map<ResearchId, ResearchItem> byId = new LinkedHashMap<>();
        for (ResearchItem item : items) {
            Preconditions.require(byId.put(item.id(), item) == null, INVALID, "Duplicate research " + item.id());
        }
        for (ResearchItem item : byId.values()) {
            for (ResearchId prerequisite : item.prerequisites()) {
                Preconditions.require(byId.containsKey(prerequisite), INVALID,
                        item.id() + " needs the unknown research " + prerequisite);
            }
        }
        this.items = Map.copyOf(byId);
        this.ordered = List.copyOf(byId.values());
        requireAcyclic();
    }

    /** Every item, in catalogue order. */
    public List<ResearchItem> items() {
        return ordered;
    }

    public Optional<ResearchItem> find(ResearchId id) {
        return Optional.ofNullable(items.get(id));
    }

    /** @throws ResearchNotFoundException if the tree has no such item */
    public ResearchItem require(ResearchId id) {
        ResearchItem item = items.get(id);
        if (item == null) {
            throw new ResearchNotFoundException(id);
        }
        return item;
    }

    /** {@code true} when {@code item} may be started given the DONE items {@code done}. */
    public boolean isUnlocked(ResearchItem item, Set<ResearchId> done) {
        if (!done.containsAll(item.prerequisites())) {
            return false;
        }
        return item.generalRequirement()
                .map(r -> doneCountingForLevel(r.level(), done) >= r.count())
                .orElse(true);
    }

    /** GENERAL items of {@code level} that count for the level rule (not bonus, not fleet) and are DONE. */
    public long doneCountingForLevel(int level, Set<ResearchId> done) {
        return done.stream().map(items::get).filter(i -> i != null && i.countsForLevel(level)).count();
    }

    /** What the DONE items add up to (discounts and Lab level: the largest; points: the sum). */
    public ResearchTotals totals(Set<ResearchId> done) {
        int lab = 0;
        int audit = 0;
        int simulation = 0;
        boolean cargo = false;
        long points = 0;
        int purchaseCap = 0;
        for (ResearchId id : done) {
            ResearchItem item = items.get(id);
            if (item == null) {
                continue; // an item removed from the catalogue counts for nothing
            }
            for (Effect e : item.effects()) {
                switch (e.kind()) {
                    case LAB_LEVEL -> lab = Math.max(lab, e.value().intValue());
                    case AUDIT_DISCOUNT_PERCENT -> audit = Math.max(audit, e.value().intValue());
                    case SIMULATION_DISCOUNT_PERCENT -> simulation = Math.max(simulation, e.value().intValue());
                    case CARGO_UNLOCKED -> cargo = true;
                    case CHARACTERISTIC_POINTS -> points += e.value();
                    case PURCHASE_DISCOUNT_CAP_BP -> purchaseCap = Math.max(purchaseCap, e.value().intValue());
                    case BANK_UNLOCK, AIRCRAFT_UNLOCK, SERVICE_UNLOCK, CARGO_SERVICE_UNLOCK, HIRING_DISCOUNT_PERCENT,
                         TRAINING_DISCOUNT_PERCENT, MANAGER_COVER_BONUS -> { } // used by other services only
                }
            }
        }
        return new ResearchTotals(lab, audit, simulation, cargo, points, purchaseCap);
    }

    /**
     * The effects published when {@code item} completes, {@code doneAfter} including it: totals carry
     * the player's new total, the others the item's own effects.
     */
    public List<Effect> effectsOnCompletion(ResearchItem item, Set<ResearchId> doneAfter) {
        return item.effects().stream()
                .map(e -> e.kind().isTotal() ? e.withValue(largest(e.kind(), doneAfter)) : e).toList();
    }

    /** The largest value of {@code kind} among the DONE items: the player's total. */
    private long largest(EffectKind kind, Set<ResearchId> done) {
        return done.stream().map(items::get).filter(Objects::nonNull).flatMap(i -> i.effects().stream())
                .filter(e -> e.kind() == kind).mapToLong(Effect::value).max().orElse(0);
    }

    private void requireAcyclic() {
        Set<ResearchId> finished = new HashSet<>();
        for (ResearchId id : items.keySet()) {
            visit(id, new HashSet<>(), finished, new ArrayList<>());
        }
    }

    private void visit(ResearchId id, Set<ResearchId> onPath, Set<ResearchId> finished, List<ResearchId> path) {
        if (finished.contains(id)) {
            return;
        }
        path.add(id);
        Preconditions.require(onPath.add(id), INVALID, "Prerequisite cycle " + path);
        for (ResearchId prerequisite : items.get(id).prerequisites()) {
            visit(prerequisite, onPath, finished, path);
        }
        onPath.remove(id);
        path.remove(path.size() - 1);
        finished.add(id);
    }
}
