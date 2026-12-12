package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.exception.ResearchNotFoundException;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchKind;
import com.airlinemanager.research.domain.model.ResearchTotals;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static com.airlinemanager.research.domain.Fixtures.briefTree;
import static com.airlinemanager.research.domain.Fixtures.id;
import static com.airlinemanager.research.domain.Fixtures.ids;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResearchTreeTest {

    final ResearchTree tree = briefTree();

    boolean unlocked(String item, Set<ResearchId> done) {
        return tree.isUnlocked(tree.require(id(item)), done);
    }

    @Test
    void levelOneAndTheFirstModelsOfEachBranchAreOpenFromTheStart() {
        for (String open : List.of("GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-CARGO-1",
                "AIR-AL-140", "AIR-MR-170")) {
            assertThat(unlocked(open, Set.of())).as(open).isTrue();
        }
        assertThat(unlocked("GEN-BONUS-1", Set.of())).isFalse();
        assertThat(unlocked("GEN-LAB-2", Set.of())).isFalse();
        assertThat(unlocked("AIR-MR-200", Set.of())).isFalse();
    }

    @Test
    void levelTwoNeedsThreeNonBonusItemsOfLevelOneAndItsChain() {
        Set<ResearchId> two = ids("GEN-LAB-1", "GEN-TEAM-1");
        assertThat(unlocked("GEN-LAB-2", two)).as("two of level 1").isFalse();
        Set<ResearchId> three = ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-CARGO-1");
        assertThat(unlocked("GEN-LAB-2", three)).as("three, chain done").isTrue();
        assertThat(unlocked("GEN-BANK-2", three)).as("three, but GEN-BANK-1 missing").isFalse();
        assertThat(unlocked("GEN-BANK-2", ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-BANK-1"))).isTrue();
    }

    @Test
    void theBonusDoesNotCountTowardTheLevelRule() {
        // only two non-bonus items of level 1 plus a bonus that could never be done this way: still locked
        assertThat(tree.doneCountingForLevel(1, ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-BONUS-1"))).isEqualTo(2);
        assertThat(unlocked("GEN-LAB-2", ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-BONUS-1"))).isFalse();
    }

    @Test
    void aBonusNeedsEveryOtherItemOfItsLevel() {
        Set<ResearchId> allButCargo = ids("GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1");
        assertThat(unlocked("GEN-BONUS-1", allButCargo)).isFalse();
        Set<ResearchId> all = ids("GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-CARGO-1");
        assertThat(unlocked("GEN-BONUS-1", all)).isTrue();
        assertThat(tree.require(id("GEN-BONUS-2")).prerequisites())
                .containsExactlyInAnyOrderElementsOf(ids("GEN-BANK-2", "GEN-LAB-2", "GEN-TEAM-2", "GEN-OFFICE-2"));
    }

    @Test
    void aircraftFollowTheirBranchInPriceOrderAndNeedAGeneralLevelByCategory() {
        assertThat(unlocked("AIR-AL-330", ids("AIR-AL-140"))).as("category 9 needs level 3").isFalse();
        assertThat(unlocked("AIR-NS-260", ids("AIR-NS-230"))).as("category 8 needs a level 2 item").isFalse();
        assertThat(unlocked("AIR-NS-260", ids("AIR-NS-230", "GEN-LAB-2"))).isTrue();
        assertThat(unlocked("AIR-NS-260", ids("GEN-LAB-2"))).as("previous model missing").isFalse();
        assertThat(unlocked("AIR-MR-500", ids("AIR-NS-400", "GEN-TEAM-3"))).as("category 10 needs level 4").isFalse();
        assertThat(unlocked("AIR-MR-500", ids("AIR-NS-400", "GEN-TEAM-4"))).isTrue();
        assertThat(tree.require(id("AIR-MR-300")).prerequisites()).containsExactly(id("AIR-NS-260"));
        assertThat(tree.require(id("AIR-AL-330")).prerequisites()).containsExactly(id("AIR-AL-140"));
    }

    @Test
    void totalsTakeTheLargestLevelAndSumThePoints() {
        ResearchTotals totals = tree.totals(ids("GEN-TEAM-1", "GEN-TEAM-2", "GEN-OFFICE-1", "GEN-LAB-1", "GEN-LAB-2",
                "GEN-LAB-3", "GEN-CARGO-1", "GEN-BONUS-1", "GEN-BONUS-2", "AIR-MR-170", "GEN-BANK-1"));
        assertThat(totals).isEqualTo(new ResearchTotals(3, 20, 15, true, 150));
        assertThat(tree.totals(Set.of())).isEqualTo(ResearchTotals.NONE);
    }

    @Test
    void completionEffectsCarryTheNewTotal() {
        ResearchItem team2 = tree.require(id("GEN-TEAM-2"));
        assertThat(tree.effectsOnCompletion(team2, ids("GEN-TEAM-1", "GEN-TEAM-2")))
                .containsExactly(Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 20L));
        ResearchItem office3 = tree.require(id("GEN-OFFICE-3"));
        assertThat(tree.effectsOnCompletion(office3, ids("GEN-OFFICE-1", "GEN-OFFICE-2", "GEN-OFFICE-3")))
                .containsExactly(Effect.of(EffectKind.SIMULATION_DISCOUNT_PERCENT, null, 45L));
        assertThat(tree.effectsOnCompletion(tree.require(id("GEN-LAB-1")), ids("GEN-LAB-1")))
                .containsExactly(Effect.of(EffectKind.LAB_LEVEL, null, 1L));
        assertThat(tree.effectsOnCompletion(tree.require(id("AIR-MR-200")), ids("AIR-MR-170", "AIR-MR-200")))
                .containsExactly(Effect.of(EffectKind.AIRCRAFT_UNLOCK, "MR-200", null));
        assertThat(tree.effectsOnCompletion(tree.require(id("GEN-BANK-3")), Set.of()))
                .containsExactly(Effect.of(EffectKind.BANK_UNLOCK, "SUMMIT", null));
        assertThat(tree.effectsOnCompletion(tree.require(id("GEN-BONUS-2")), Set.of()))
                .containsExactly(Effect.of(EffectKind.CHARACTERISTIC_POINTS, null, 100L));
    }

    @Test
    void unknownIdsAreNotFound() {
        assertThatThrownBy(() -> tree.require(id("GEN-LAB-9"))).isInstanceOf(ResearchNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "research.not_found");
        assertThat(tree.find(id("AIR-KS-40"))).isEmpty();
    }

    @Test
    void theTreeRejectsUnknownPrerequisitesCyclesAndDuplicates() {
        ResearchItem a = item("A", "B");
        ResearchItem b = item("B", "A");
        assertThatThrownBy(() -> new ResearchTree(List.of(a, b))).isInstanceOf(InvariantViolationException.class)
                .hasMessageContaining("cycle");
        assertThatThrownBy(() -> new ResearchTree(List.of(item("A", "Z")))).isInstanceOf(InvariantViolationException.class)
                .hasMessageContaining("unknown");
        assertThatThrownBy(() -> new ResearchTree(List.of(item("A"), item("A"))))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void anItemCannotNeedItselfOrHaveAWrongEffectShape() {
        assertThatThrownBy(() -> item("A", "A")).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Effect.of(EffectKind.BANK_UNLOCK, null, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Effect.of(EffectKind.LAB_LEVEL, null, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Effect.of(EffectKind.CARGO_UNLOCKED, "X", null))
                .isInstanceOf(InvariantViolationException.class);
    }

    static ResearchItem item(String id, String... prerequisites) {
        return new ResearchItem(ResearchId.of(id), Track.GENERAL, 1, ResearchKind.LAB, id, 1, Duration.ofMinutes(1),
                java.util.Arrays.stream(prerequisites).map(ResearchId::of).toList(), null,
                Effect.of(EffectKind.LAB_LEVEL, null, 1L));
    }
}
