package com.airlinemanager.progression.application;

import com.airlinemanager.progression.application.port.in.CharacteristicPointsView;
import com.airlinemanager.progression.application.port.in.GrantCharacteristicPointsUseCase.Outcome;
import com.airlinemanager.progression.application.port.in.PlayerNameFact;
import com.airlinemanager.progression.application.port.in.ReplicatePlayerNameUseCase;
import com.airlinemanager.progression.application.port.in.ResearchGrantFact;
import com.airlinemanager.progression.domain.event.CharacteristicPointsAllocated;
import com.airlinemanager.progression.domain.exception.InvalidCharacteristicException;
import com.airlinemanager.progression.domain.exception.PointsUnavailableException;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9 brief, A, with fakes: research grants once per research; allocations; display names. */
class CharacteristicPointsUseCasesTest {

    final ProgressionHarness h = new ProgressionHarness();
    final PlayerId player = ProgressionHarness.player();

    Outcome grant(UUID eventId, String research, long points) {
        return h.grant.researchCompleted(new ResearchGrantFact(eventId, player, research, points));
    }

    @Test
    void aResearchPaysItsPointsOnce() {
        UUID event = UUID.randomUUID();
        assertThat(grant(event, "GEN-BONUS-1", 50)).isEqualTo(Outcome.GRANTED);
        assertThat(h.points.locks).containsExactly("grant:GEN-BONUS-1", "row:" + player, "advisory:" + player,
                "row:" + player);
        assertThat(grant(event, "GEN-BONUS-1", 50)).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(grant(UUID.randomUUID(), "GEN-BONUS-1", 50)).isEqualTo(Outcome.DUPLICATE_RESEARCH);
        assertThat(grant(UUID.randomUUID(), "GEN-BONUS-2", 100)).isEqualTo(Outcome.GRANTED);
        assertThat(grant(UUID.randomUUID(), "GEN-LAB-1", 0)).isEqualTo(Outcome.NO_POINTS);
        assertThat(h.getPoints.characteristicPoints(player).unallocated()).isEqualTo(150);
        assertThat(h.events.published).isEmpty();
    }

    @Test
    void anAllocationIsStoredAndPublished() {
        grant(UUID.randomUUID(), "GEN-BONUS-1", 50);
        h.allocate.allocate(player, "comfort", 30);
        CharacteristicPointsView view = h.getPoints.characteristicPoints(player);
        assertThat(view.unallocated()).isEqualTo(20);
        assertThat(view.allocated()).containsEntry(Characteristic.COMFORT, 30).containsEntry(Characteristic.EXTRAS, 0)
                .hasSize(5);
        assertThat(view.capPerCharacteristic()).isEqualTo(300);
        assertThat(view.step()).isEqualTo(10);
        assertThat(h.events.of(CharacteristicPointsAllocated.class)).singleElement().satisfies(e -> {
            assertThat(e.total()).isEqualTo(30);
            assertThat(e.points()).isEqualTo(30);
            assertThat(e.unallocated()).isEqualTo(20);
        });
    }

    @Test
    void aPlayerWithoutPointsGetsPointsUnavailableAndNothingIsStored() {
        assertThatThrownBy(() -> h.allocate.allocate(player, "EXTRAS", 10))
                .isInstanceOf(PointsUnavailableException.class);
        assertThatThrownBy(() -> h.allocate.allocate(player, "SAFETY", 10))
                .isInstanceOf(InvalidCharacteristicException.class);
        assertThat(h.points.rows).isEmpty();
        CharacteristicPointsView view = h.getPoints.characteristicPoints(player);
        assertThat(view.unallocated()).isZero();
        assertThat(view.allocated().values()).containsOnly(0);
    }

    @Test
    void theNewestDisplayNameWins() {
        Instant t = Instant.parse("2026-12-14T10:00:00Z");
        assertThat(h.replicateNames.playerName(new PlayerNameFact(UUID.randomUUID(), t, player, "New Air")))
                .isEqualTo(ReplicatePlayerNameUseCase.Outcome.APPLIED);
        assertThat(h.replicateNames.playerName(new PlayerNameFact(UUID.randomUUID(), t.minusSeconds(1), player,
                "Old Air"))).isEqualTo(ReplicatePlayerNameUseCase.Outcome.STALE_EVENT);
        assertThat(h.names.rows.get(player).name()).isEqualTo("New Air");
    }
}
