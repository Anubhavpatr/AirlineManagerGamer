package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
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

/** Round 13 brief U-a and U-b: the cargo track and the staff perk items. */
class CargoAndStaffResearchTest {

    final ResearchTree tree = fullTree();

    boolean unlocked(String item, Set<ResearchId> done) {
        return tree.isUnlocked(tree.require(id(item)), done);
    }

    @Test
    void theCargoTrackOpensWithTheCargoOption() {
        assertThat(unlocked("CRG-KF-20", ids())).isFalse();
        assertThat(unlocked("CRG-KF-20", ids("GEN-CARGO-1"))).isTrue();
        assertThat(unlocked("CRG-AF-60", ids("GEN-CARGO-1"))).isFalse();
        assertThat(unlocked("CRG-AF-60", ids("GEN-CARGO-1", "CRG-KF-20"))).isTrue();
        assertThat(unlocked("CRG-AF-120", ids("GEN-CARGO-1", "CRG-KF-20"))).isFalse();
        assertThat(unlocked("CRG-AF-120", ids("GEN-CARGO-1", "CRG-KF-20", "CRG-AF-60"))).isTrue();
        for (String[] service : Fixtures.CARGO_SERVICES) {
            assertThat(unlocked("CRG-SVC-" + service[0], ids())).isFalse();
            assertThat(unlocked("CRG-SVC-" + service[0], ids("GEN-CARGO-1"))).isTrue();
        }
    }

    @Test
    void aCargoServiceUnlocksBothSides() {
        assertThat(tree.effectsOnCompletion(tree.require(id("CRG-SVC-COLD_CHAIN")),
                ids("GEN-CARGO-1", "CRG-SVC-COLD_CHAIN"))).containsExactly(
                Effect.of(EffectKind.CARGO_SERVICE_UNLOCK, "COLD_CHAIN:BUDGET", null),
                Effect.of(EffectKind.CARGO_SERVICE_UNLOCK, "COLD_CHAIN:PREMIUM", null));
    }

    @Test
    void staffPerksAreAChainThatDoesNotCountForTheLevels() {
        assertThat(unlocked("GEN-STAFF-1", ids())).isTrue();
        assertThat(unlocked("GEN-STAFF-2", ids("GEN-STAFF-1", "GEN-BANK-1", "GEN-LAB-1"))).isFalse(); // two of three
        assertThat(unlocked("GEN-STAFF-2", ids("GEN-STAFF-1", "GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1"))).isTrue();
        assertThat(unlocked("GEN-STAFF-2", ids("GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1"))).isFalse();
        assertThat(tree.doneCountingForLevel(1, ids("GEN-STAFF-1", "CRG-KF-20"))).isZero();
        assertThat(tree.items()).filteredOn(ResearchItem::isBonus)
                .allSatisfy(b -> assertThat(b.prerequisites()).noneMatch(p -> p.value().startsWith("GEN-STAFF")));
    }

    @Test
    void staffPerksPublishTheirTotals() {
        assertThat(tree.effectsOnCompletion(tree.require(id("GEN-STAFF-3")),
                ids("GEN-STAFF-1", "GEN-STAFF-2", "GEN-STAFF-3")))
                .containsExactly(Effect.of(EffectKind.MANAGER_COVER_BONUS, null, 10L));
    }

    @Test
    void kindsStayOnTheirTracksAndCargoRefsAreChecked() {
        Effect any = Effect.of(EffectKind.CARGO_UNLOCKED, null, null);
        assertThatThrownBy(() -> item(Track.CARGO, ResearchKind.CARGO, any))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> item(Track.CARGO, ResearchKind.STAFF, any))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(item(Track.CARGO, ResearchKind.AIRCRAFT, any).track()).isEqualTo(Track.CARGO);
        assertThatThrownBy(() -> Effect.of(EffectKind.CARGO_SERVICE_UNLOCK, "COLD_CHAIN", null))
                .isInstanceOf(InvariantViolationException.class);
    }

    private static ResearchItem item(Track track, ResearchKind kind, Effect effect) {
        return new ResearchItem(id("X"), track, 1, kind, "x", 1, Duration.ofSeconds(1), List.of(), null, effect);
    }
}
