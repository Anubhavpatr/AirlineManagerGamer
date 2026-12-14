package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.GeneralRequirement;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchKind;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static com.airlinemanager.research.domain.Fixtures.fullTree;
import static com.airlinemanager.research.domain.Fixtures.id;
import static com.airlinemanager.research.domain.Fixtures.ids;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 11 (brief S-c, F-a, ADR 0038): the services track, its unlocks and the fleet purchasing items. */
class ServicesAndFleetResearchTest {

    final ResearchTree tree = fullTree();

    boolean unlocked(String item, Set<ResearchId> done) {
        return tree.isUnlocked(tree.require(id(item)), done);
    }

    @Test
    void levelOneServicesNeedTwoGeneralLevelOneItems() {
        assertThat(unlocked("SRV-LOUNGES-PREMIUM", Set.of())).isFalse();
        assertThat(unlocked("SRV-LOUNGES-PREMIUM", ids("GEN-LAB-1"))).isFalse();
        assertThat(unlocked("SRV-LOUNGES-PREMIUM", ids("GEN-LAB-1", "GEN-TEAM-1"))).isTrue();
        assertThat(unlocked("SRV-CREW_RATIO-BUDGET", ids("GEN-LAB-1", "GEN-CARGO-1"))).isTrue();
        assertThat(unlocked("SRV-CLUB-PREMIUM", ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1")))
                .as("partners need general level 2").isFalse();
    }

    @Test
    void levelTwoServicesNeedTwoGeneralLevelTwoItems() {
        Set<ResearchId> done = ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-LAB-2");
        assertThat(unlocked("SRV-SAFETY_AUDITS-PREMIUM", done)).isFalse();
        done.add(id("GEN-TEAM-2"));
        assertThat(unlocked("SRV-SAFETY_AUDITS-PREMIUM", done)).isTrue();
    }

    @Test
    void servicesItemsDoNotCountTowardTheGeneralLevelRule() {
        Set<ResearchId> done = ids("GEN-LAB-1", "GEN-TEAM-1", "SRV-DESKS-PREMIUM", "SRV-DESKS-BUDGET");
        assertThat(tree.doneCountingForLevel(1, done)).isEqualTo(2);
        assertThat(unlocked("GEN-LAB-2", done)).isFalse();
    }

    @Test
    void fleetItemsFormAChainOnTheGeneralLevelRule() {
        Set<ResearchId> levelOne = ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1");
        assertThat(unlocked("GEN-FLEET-1", ids("GEN-LAB-1", "GEN-TEAM-1"))).isFalse();
        assertThat(unlocked("GEN-FLEET-1", levelOne)).isTrue();
        Set<ResearchId> levelTwo = ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-LAB-2", "GEN-TEAM-2", "GEN-OFFICE-2");
        assertThat(unlocked("GEN-FLEET-2", levelTwo)).as("GEN-FLEET-1 missing").isFalse();
        levelTwo.add(id("GEN-FLEET-1"));
        assertThat(unlocked("GEN-FLEET-2", levelTwo)).isTrue();
        assertThat(unlocked("GEN-FLEET-3", levelTwo)).isFalse();
    }

    @Test
    void fleetItemsDoNotCountTowardTheLevelRuleNorBlockTheBonus() {
        Set<ResearchId> done = ids("GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-LAB-2", "GEN-TEAM-2", "GEN-FLEET-1");
        assertThat(tree.doneCountingForLevel(2, done)).isEqualTo(2);
        assertThat(unlocked("GEN-LAB-3", done)).isFalse();
        for (int level = 1; level <= 4; level++) {
            assertThat(tree.require(id("GEN-BONUS-" + level)).prerequisites())
                    .noneMatch(p -> p.value().startsWith("GEN-FLEET"));
        }
    }

    @Test
    void completionEffects() {
        ResearchItem premium = tree.require(id("SRV-LOUNGES-PREMIUM"));
        assertThat(tree.effectsOnCompletion(premium, ids("SRV-LOUNGES-PREMIUM")))
                .containsExactly(Effect.of(EffectKind.SERVICE_UNLOCK, "LOUNGES:PREMIUM", null));
        ResearchItem budget = tree.require(id("SRV-SAFETY_AUDITS-BUDGET"));
        assertThat(tree.effectsOnCompletion(budget, ids("SRV-SAFETY_AUDITS-BUDGET")))
                .containsExactly(Effect.of(EffectKind.SERVICE_UNLOCK, "SAFETY_AUDITS:BUDGET", null));

        ResearchItem second = tree.require(id("GEN-FLEET-2"));
        assertThat(tree.effectsOnCompletion(second, ids("GEN-FLEET-1", "GEN-FLEET-2")))
                .containsExactly(Effect.of(EffectKind.PURCHASE_DISCOUNT_CAP_BP, null, 1_000L));
        assertThat(tree.totals(ids("GEN-FLEET-1", "GEN-FLEET-2", "GEN-FLEET-3")).purchaseDiscountCapBp()).isEqualTo(1_200);
        assertThat(tree.totals(Set.of()).purchaseDiscountCapBp()).isZero();
    }

    @Test
    void theNewKindsKeepTheirTracks() {
        assertThatThrownBy(() -> new ResearchItem(id("X"), Track.GENERAL, 1, ResearchKind.SERVICE, "x", 1,
                Duration.ofSeconds(1), List.of(), null, Effect.of(EffectKind.SERVICE_UNLOCK, "DESKS:PREMIUM", null)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new ResearchItem(id("X"), Track.SERVICES, 1, ResearchKind.FLEET, "x", 1,
                Duration.ofSeconds(1), List.of(), new GeneralRequirement(1, 2),
                Effect.of(EffectKind.PURCHASE_DISCOUNT_CAP_BP, null, 800L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Effect.of(EffectKind.SERVICE_UNLOCK, "DESKS", null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Effect.of(EffectKind.SERVICE_UNLOCK, "DESKS:PREMIUM", 1L))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Effect.of(EffectKind.PURCHASE_DISCOUNT_CAP_BP, null, null))
                .isInstanceOf(InvariantViolationException.class);
    }
}
