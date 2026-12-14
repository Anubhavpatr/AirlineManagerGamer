package com.airlinemanager.fleet.application;

import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryAircraftRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryModelCatalogue;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryModelUnlocks;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryRouteReplica;
import com.airlinemanager.fleet.application.InMemoryFakes.MutableClock;
import com.airlinemanager.fleet.application.InMemoryFakes.RecordingEventPublisher;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
import com.airlinemanager.fleet.application.service.GetModelsService;
import com.airlinemanager.fleet.application.service.OrderAircraftService;
import com.airlinemanager.fleet.application.service.RouteCategoryStore;
import com.airlinemanager.fleet.application.service.RouteResolver;
import com.airlinemanager.fleet.application.service.UnlockModelsService;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 8 (brief section C.1, ADR 0028): the research gate on orders, the catalogue flags and the unlock replica. */
class ResearchUnlockUseCasesTest {

    /** {@code LONG} (NS-260) gated as fleet V7 seeds it. */
    static final AircraftModel GATED = new AircraftModel(LONG.id(), LONG.name(), LONG.maker(), LONG.rangeKm(),
            LONG.cruiseKmh(), LONG.category(), LONG.cabinUnits(), LONG.maxBusiness(), LONG.maxFirst(), LONG.price(),
            LONG.checkACost(), LONG.checkDCost(), "AIR-NS-260");
    static final CabinLayout CABIN = new CabinLayout(200, 20, 0);

    final InMemoryModelCatalogue catalogue = new InMemoryModelCatalogue(SMALL, GATED);
    final InMemoryModelUnlocks unlocks = new InMemoryModelUnlocks();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final InMemoryAircraftRepository aircraft = new InMemoryAircraftRepository();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);
    final InMemoryRouteReplica replica = new InMemoryRouteReplica();

    final UnlockModelsService unlock = new UnlockModelsService(catalogue, unlocks,
            new InMemoryFakes.InMemoryDiscountCaps(), inbox);
    final OrderAircraftService order = new OrderAircraftService(catalogue, aircraft, unlocks, events, new Random(1),
            clock);
    final GetModelsService models = new GetModelsService(catalogue,
            new RouteResolver(replica, new InMemoryFakes.FakeRunwayCategories(), new RouteCategoryStore(replica)),
            unlocks);

    UnlockModelsUseCase.Outcome completed(UUID eventId, String... refs) {
        return unlock.researchCompleted(new ResearchCompletedFact(eventId, Instant.parse("2026-12-14T10:00:00Z"),
                PLAYER, "AIR-NS-260", List.of(refs)));
    }

    // --- domain rule -------------------------------------------------------------------------------

    @Test
    void aModelWithoutResearchIsNeverLocked() {
        assertThat(SMALL.isGated()).isFalse();
        assertThat(SMALL.isLockedFor(Set.of())).isFalse();
        SMALL.requireUnlockedFor(Set.of());
    }

    @Test
    void aGatedModelIsLockedUntilUnlocked() {
        assertThat(GATED.isGated()).isTrue();
        assertThat(GATED.isLockedFor(Set.of())).isTrue();
        assertThat(GATED.isLockedFor(Set.of(SMALL.id()))).isTrue();
        assertThat(GATED.isLockedFor(Set.of(GATED.id()))).isFalse();
        assertThatThrownBy(() -> GATED.requireUnlockedFor(Set.of()))
                .isInstanceOfSatisfying(ModelLockedException.class, e -> {
                    assertThat(e.code()).isEqualTo("fleet.model_locked");
                    assertThat(e.unlockResearchId()).isEqualTo("AIR-NS-260");
                });
    }

    // --- order guard -------------------------------------------------------------------------------

    @Test
    void orderingALockedModelIsRefusedAndWritesNothing() {
        assertThatThrownBy(() -> order.order(new OrderAircraftCommand(PLAYER, GATED.id(), CABIN)))
                .isInstanceOf(ModelLockedException.class);
        assertThat(events.published).isEmpty();
        assertThat(aircraft.findByPlayer(PLAYER)).isEmpty();
    }

    @Test
    void anOpenModelNeedsNoUnlock() {
        order.order(new OrderAircraftCommand(PLAYER, SMALL.id(), new CabinLayout(30, 6, 0)));
        assertThat(aircraft.findByPlayer(PLAYER)).hasSize(1);
    }

    @Test
    void afterTheUnlockTheModelCanBeOrderedByThatPlayerOnly() {
        completed(UUID.randomUUID(), "NS-260");
        order.order(new OrderAircraftCommand(PLAYER, GATED.id(), CABIN));
        assertThat(aircraft.findByPlayer(PLAYER)).hasSize(1);
        assertThatThrownBy(() -> order.order(new OrderAircraftCommand(OTHER_PLAYER, GATED.id(), CABIN)))
                .isInstanceOf(ModelLockedException.class);
    }

    // --- catalogue ---------------------------------------------------------------------------------

    @Test
    void theCatalogueFlagsLockedModelsPerPlayer() {
        assertThat(models.listModels(PLAYER)).extracting(ModelView::locked).containsExactly(false, true);
        completed(UUID.randomUUID(), "NS-260");
        assertThat(models.listModels(PLAYER)).extracting(ModelView::locked).containsExactly(false, false);
        assertThat(models.listModels(OTHER_PLAYER)).extracting(ModelView::locked).containsExactly(false, true);
    }

    // --- unlock replica ----------------------------------------------------------------------------

    @Test
    void anUnlockIsRecordedOnceEvenWhenRepeated() {
        assertThat(completed(UUID.randomUUID(), "NS-260")).isEqualTo(new UnlockModelsUseCase.Outcome(false, 1, 0));
        assertThat(completed(UUID.randomUUID(), "NS-260")).isEqualTo(new UnlockModelsUseCase.Outcome(false, 0, 0));
        assertThat(unlocks.unlockedBy(PLAYER)).containsExactly(new AircraftModelId("NS-260"));
    }

    @Test
    void aRedeliveredEventIsADuplicate() {
        UUID eventId = UUID.randomUUID();
        completed(eventId, "NS-260");
        assertThat(completed(eventId, "NS-260").duplicateEvent()).isTrue();
    }

    @Test
    void unknownMalformedAndOpenModelsAreIgnoredNotErrors() {
        assertThat(completed(UUID.randomUUID(), "ZZ-999", "not a model", "KS-40", "NS-260"))
                .isEqualTo(new UnlockModelsUseCase.Outcome(false, 1, 3));
        assertThat(unlocks.unlockedBy(PLAYER)).containsExactly(new AircraftModelId("NS-260"));
    }
}
