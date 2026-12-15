package com.airlinemanager.research.application;

import com.airlinemanager.research.application.InMemoryFakes.FixedCatalogue;
import com.airlinemanager.research.application.InMemoryFakes.InMemoryConversions;
import com.airlinemanager.research.application.InMemoryFakes.InMemoryCursors;
import com.airlinemanager.research.application.InMemoryFakes.InMemoryGameClocks;
import com.airlinemanager.research.application.InMemoryFakes.InMemoryPlayerResearch;
import com.airlinemanager.research.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.research.application.InMemoryFakes.MutableClock;
import com.airlinemanager.research.application.InMemoryFakes.RecordingPublisher;
import com.airlinemanager.research.application.port.in.BudgetOutcome;
import com.airlinemanager.research.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.research.application.port.in.ItemView;
import com.airlinemanager.research.application.port.in.JobRowOutcome;
import com.airlinemanager.research.application.port.in.LabView;
import com.airlinemanager.research.application.port.in.OpenResearchProfileUseCase;
import com.airlinemanager.research.application.port.in.PlayerCreatedFact;
import com.airlinemanager.research.application.port.in.ResearchOverview;
import com.airlinemanager.research.application.port.in.WalletAnswerCommand;
import com.airlinemanager.research.application.service.BudgetService;
import com.airlinemanager.research.application.service.CompletionService;
import com.airlinemanager.research.application.service.GetLabService;
import com.airlinemanager.research.application.service.GetResearchService;
import com.airlinemanager.research.application.service.HandleWalletAnswerService;
import com.airlinemanager.research.application.service.OpenResearchProfileService;
import com.airlinemanager.research.application.service.PaymentTimeoutService;
import com.airlinemanager.research.application.service.ProfileOpener;
import com.airlinemanager.research.application.service.RequestLabConversionService;
import com.airlinemanager.research.application.service.StartResearchService;
import com.airlinemanager.research.domain.event.BudgetCreditRequested;
import com.airlinemanager.research.domain.event.LabCreditRequested;
import com.airlinemanager.research.domain.event.LabDebitRequested;
import com.airlinemanager.research.domain.event.LabRefundRequested;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.event.ResearchPaymentRequested;
import com.airlinemanager.research.domain.event.ResearchRefundRequested;
import com.airlinemanager.research.domain.event.ResearchStarted;
import com.airlinemanager.research.domain.exception.LabConversionNotFoundException;
import com.airlinemanager.research.domain.exception.LabLimitException;
import com.airlinemanager.research.domain.exception.ResearchBusyException;
import com.airlinemanager.research.domain.model.DailyBudget;
import com.airlinemanager.research.domain.model.DurationScale;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.GameClock;
import com.airlinemanager.research.domain.model.ItemStatus;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabLimits;
import com.airlinemanager.research.domain.model.LabStatus;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchRequestIds;
import com.airlinemanager.research.domain.model.StartOutcome;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static com.airlinemanager.research.domain.Fixtures.NOW;
import static com.airlinemanager.research.domain.Fixtures.OTHER;
import static com.airlinemanager.research.domain.Fixtures.PLAYER;
import static com.airlinemanager.research.domain.Fixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The research and Lab sagas, the budget and the jobs' use cases, end to end over in-memory ports. */
class ResearchFlowTest {

    static final Instant GAME_EPOCH = Instant.parse("2066-03-10T00:00:00Z");
    static final LocalDate DAY_1 = LocalDate.parse("2066-03-10");
    static final Duration TIMEOUT = Duration.ofMinutes(2);

    final MutableClock clock = new MutableClock(NOW);
    final RecordingPublisher events = new RecordingPublisher();
    final FixedCatalogue catalogue = new FixedCatalogue();
    final InMemoryPlayerResearch researches = new InMemoryPlayerResearch();
    final InMemoryCursors cursors = new InMemoryCursors();
    final InMemoryConversions conversions = new InMemoryConversions();
    final InMemoryGameClocks clocks = new InMemoryGameClocks();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProfileOpener opener = new ProfileOpener(researches, cursors);
    final DailyBudget budget = new DailyBudget(200_000, 100_000);
    final LabLimits limits = new LabLimits(100_000, 1_000_000);

    final OpenResearchProfileService open = new OpenResearchProfileService(opener, inbox, clock);
    final StartResearchService start = new StartResearchService(researches, opener, catalogue, events, DurationScale.REAL, clock);
    final GetResearchService get = new GetResearchService(researches, catalogue, budget, DurationScale.REAL, clock);
    final HandleWalletAnswerService wallet = new HandleWalletAnswerService(researches, conversions, catalogue, inbox,
            events, DurationScale.REAL, clock);
    final CompletionService completion = new CompletionService(researches, catalogue, events, clock);
    final PaymentTimeoutService timeouts = new PaymentTimeoutService(researches, conversions, events, clock, TIMEOUT);
    final BudgetService budgets = new BudgetService(cursors, researches, catalogue, clocks, events, budget, clock, 7);
    final RequestLabConversionService lab = new RequestLabConversionService(conversions, researches, opener, catalogue,
            clocks, events, limits, clock);
    final GetLabService getLab = new GetLabService(conversions, researches, catalogue, clocks, limits, clock);

    @BeforeEach
    void startTheGameClock() {
        clocks.save(new GameClock(GAME_EPOCH, NOW, 1, NOW));
    }

    Outcome answer(WalletAnswerCommand.Kind kind, RequestId request, PlayerId player) {
        return wallet.handle(new WalletAnswerCommand(UUID.randomUUID(), kind, request, player,
                kind == WalletAnswerCommand.Kind.DEBIT_REJECTED ? "wallet.insufficient_funds" : null));
    }

    /** Starts, pays and completes a research for {@link #PLAYER}. */
    void research(String item) {
        StartOutcome started = start.start(PLAYER, id(item));
        if (started.requestId() != null) {
            answer(WalletAnswerCommand.Kind.DEBITED, started.requestId(), PLAYER);
        }
        clock.advance(Duration.ofHours(3));
        assertThat(completion.completeNext(PLAYER)).as(item).isEqualTo(JobRowOutcome.APPLIED);
    }

    // --- profile -----------------------------------------------------------------------------------

    @Test
    void playerCreatedOpensTheProfileAndTheCursorOnce() {
        PlayerCreatedFact fact = new PlayerCreatedFact(UUID.randomUUID(), NOW, PLAYER);

        assertThat(open.playerCreated(fact)).isEqualTo(OpenResearchProfileUseCase.Outcome.OPENED);
        assertThat(open.playerCreated(fact)).isEqualTo(OpenResearchProfileUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(open.playerCreated(new PlayerCreatedFact(UUID.randomUUID(), NOW, PLAYER)))
                .isEqualTo(OpenResearchProfileUseCase.Outcome.ALREADY_OPEN);
        assertThat(researches.rows).containsOnlyKeys(PLAYER);
        assertThat(cursors.rows.get(PLAYER).lastCreditedGameDay()).isNull();
    }

    @Test
    void aPlayerWithoutAProfileSeesTheFreshTree() {
        ResearchOverview overview = get.overview(PLAYER);

        assertThat(overview.labLevel()).isZero();
        assertThat(overview.dailyBudget()).isEqualTo(200_000);
        assertThat(overview.active()).isNull();
        assertThat(overview.items()).hasSize(30 + 24 + 3 + 9 + 3);
        assertThat(overview.items()).filteredOn(v -> v.status() == ItemStatus.AVAILABLE).hasSize(8); // GEN-STAFF-1 since round 13
        assertThat(researches.rows).as("a read creates nothing").isEmpty();
    }

    // --- research saga -----------------------------------------------------------------------------

    @Test
    void startingAResearchAsksForTheDebitAndTheDebitStartsIt() {
        StartOutcome started = start.start(PLAYER, id("GEN-LAB-1"));

        assertThat(started.status()).isEqualTo(ItemStatus.PAYMENT_PENDING);
        assertThat(researches.rows).as("lazily opened").containsKey(PLAYER);
        assertThat(events.of(ResearchPaymentRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(500_000);
            assertThat(e.requestId()).isEqualTo(started.requestId());
        });
        assertThatThrownBy(() -> start.start(PLAYER, id("GEN-TEAM-1"))).isInstanceOf(ResearchBusyException.class);

        clock.advance(Duration.ofSeconds(2));
        assertThat(answer(WalletAnswerCommand.Kind.DEBITED, started.requestId(), PLAYER)).isEqualTo(Outcome.RESEARCH_STARTED);
        assertThat(events.of(ResearchStarted.class)).singleElement().satisfies(e ->
                assertThat(e.completesAt()).isEqualTo(NOW.plusSeconds(2).plus(Duration.ofMinutes(5))));

        ItemView view = get.item(PLAYER, id("GEN-LAB-1"));
        assertThat(view.status()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(get.overview(PLAYER).active().item().id()).isEqualTo(id("GEN-LAB-1"));
    }

    @Test
    void aRejectedDebitMakesTheResearchAvailable() {
        StartOutcome started = start.start(PLAYER, id("GEN-LAB-1"));

        assertThat(answer(WalletAnswerCommand.Kind.DEBIT_REJECTED, started.requestId(), PLAYER))
                .isEqualTo(Outcome.RESEARCH_REJECTED);

        assertThat(get.item(PLAYER, id("GEN-LAB-1")).status()).isEqualTo(ItemStatus.AVAILABLE);
        assertThat(start.start(PLAYER, id("GEN-LAB-1")).requestId())
                .isEqualTo(ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 2));
    }

    @Test
    void aRepeatedWalletEventIsIgnored() {
        StartOutcome started = start.start(PLAYER, id("GEN-LAB-1"));
        WalletAnswerCommand debited = new WalletAnswerCommand(UUID.randomUUID(), WalletAnswerCommand.Kind.DEBITED,
                started.requestId(), PLAYER, null);

        assertThat(wallet.handle(debited)).isEqualTo(Outcome.RESEARCH_STARTED);
        assertThat(wallet.handle(debited)).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(events.of(ResearchStarted.class)).hasSize(1);
    }

    @Test
    void walletAnswersToOtherServicesRequestsAreIgnored() {
        assertThat(answer(WalletAnswerCommand.Kind.DEBITED, RequestId.newId(), PLAYER)).isEqualTo(Outcome.UNKNOWN_REQUEST);
        assertThat(answer(WalletAnswerCommand.Kind.CREDITED, ResearchRequestIds.budget(PLAYER, DAY_1), PLAYER))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
        assertThat(events.published).isEmpty();
    }

    @Test
    void anOverduePaymentIsCancelledByTheJobAndALateDebitIsRefunded() {
        StartOutcome started = start.start(PLAYER, id("GEN-TEAM-1"));
        clock.advance(TIMEOUT.minusSeconds(1));
        assertThat(timeouts.claimOverdueResearch(null, 25)).isEmpty();

        clock.advance(Duration.ofSeconds(1));
        assertThat(timeouts.claimOverdueResearch(null, 25)).containsExactly(PLAYER);
        assertThat(timeouts.cancelOverdueResearch(PLAYER)).isEqualTo(JobRowOutcome.APPLIED);
        assertThat(timeouts.cancelOverdueResearch(PLAYER)).as("re-check").isEqualTo(JobRowOutcome.NOTHING_DUE);
        assertThat(get.item(PLAYER, id("GEN-TEAM-1")).status()).isEqualTo(ItemStatus.AVAILABLE);

        assertThat(answer(WalletAnswerCommand.Kind.DEBITED, started.requestId(), PLAYER)).isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(events.of(ResearchRefundRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(300_000);
            assertThat(e.refundRequestId()).isEqualTo(ResearchRequestIds.purchaseRefund(PLAYER, id("GEN-TEAM-1"), 1));
        });
        assertThat(answer(WalletAnswerCommand.Kind.DEBITED, started.requestId(), PLAYER)).isEqualTo(Outcome.NO_CHANGE);
        assertThat(events.of(ResearchRefundRequested.class)).hasSize(1);
    }

    @Test
    void theJobBacksOffFromABusyPlayer() {
        start.start(PLAYER, id("GEN-TEAM-1"));
        clock.advance(TIMEOUT);
        researches.locked.add(PLAYER);
        assertThat(timeouts.cancelOverdueResearch(PLAYER)).isEqualTo(JobRowOutcome.BUSY);
    }

    @Test
    void completionPublishesEffectsWithTotalsAndRaisesTheBudget() {
        research("GEN-LAB-1");
        research("GEN-TEAM-1");
        research("GEN-OFFICE-1");
        events.clear();
        StartOutcome started = start.start(PLAYER, id("GEN-OFFICE-2"));
        answer(WalletAnswerCommand.Kind.DEBITED, started.requestId(), PLAYER);

        clock.advance(Duration.ofMinutes(19));
        assertThat(completion.claimDue(null, 25)).isEmpty();
        clock.advance(Duration.ofMinutes(1));
        assertThat(completion.claimDue(null, 25)).containsExactly(PLAYER);
        assertThat(completion.completeNext(PLAYER)).isEqualTo(JobRowOutcome.APPLIED);
        assertThat(completion.completeNext(PLAYER)).as("once").isEqualTo(JobRowOutcome.NOTHING_DUE);

        assertThat(events.of(ResearchCompleted.class)).singleElement().satisfies(e -> {
            assertThat(e.researchId()).isEqualTo(id("GEN-OFFICE-2"));
            assertThat(e.level()).isEqualTo(2);
            assertThat(e.effects()).containsExactly(Effect.of(EffectKind.SIMULATION_DISCOUNT_PERCENT, null, 30L));
        });
        ResearchOverview overview = get.overview(PLAYER);
        assertThat(overview.totals().simulationDiscountPercent()).isEqualTo(30);
        assertThat(overview.totals().auditDiscountPercent()).isEqualTo(10);
        assertThat(overview.labLevel()).isEqualTo(1);
        assertThat(overview.dailyBudget()).isEqualTo(300_000);
        assertThat(overview.active()).isNull();
    }

    @Test
    void aServicesItemCompletesWithItsServiceUnlock() {
        research("GEN-LAB-1");
        research("GEN-TEAM-1");
        events.clear();
        research("SRV-LOUNGES-PREMIUM");

        assertThat(events.of(ResearchCompleted.class)).singleElement().satisfies(e -> {
            assertThat(e.track()).isEqualTo(Track.SERVICES);
            assertThat(e.level()).isEqualTo(1);
            assertThat(e.effects()).containsExactly(Effect.of(EffectKind.SERVICE_UNLOCK, "LOUNGES:PREMIUM", null));
        });
    }

    @Test
    void fleetPurchasingPublishesThePlayersNewTotalCap() {
        research("GEN-LAB-1");
        research("GEN-TEAM-1");
        research("GEN-OFFICE-1");
        research("GEN-LAB-2");
        research("GEN-TEAM-2");
        research("GEN-OFFICE-2");
        research("GEN-FLEET-1");
        events.clear();
        research("GEN-FLEET-2");

        assertThat(events.of(ResearchCompleted.class)).singleElement().satisfies(e -> {
            assertThat(e.track()).isEqualTo(Track.GENERAL);
            assertThat(e.effects()).containsExactly(Effect.of(EffectKind.PURCHASE_DISCOUNT_CAP_BP, null, 1_000L));
        });
        assertThat(get.overview(PLAYER).totals().purchaseDiscountCapBp()).isEqualTo(1_000);
    }

    @Test
    void theFreeBonusRunsWithoutThePayment() {
        for (String item : new String[]{"GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-CARGO-1"}) {
            research(item);
        }
        events.clear();

        StartOutcome bonus = start.start(PLAYER, id("GEN-BONUS-1"));

        assertThat(bonus.requestId()).isNull();
        assertThat(bonus.status()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(events.of(ResearchPaymentRequested.class)).isEmpty();
        assertThat(events.of(ResearchStarted.class)).hasSize(1);
    }

    // --- budget ------------------------------------------------------------------------------------

    @Test
    void theBudgetIsCreditedOncePerGameDayWithItsDeterministicRequestId() {
        open.playerCreated(new PlayerCreatedFact(UUID.randomUUID(), NOW, PLAYER));

        assertThat(budgets.currentGameDay()).contains(DAY_1);
        assertThat(budgets.claimDue(null, DAY_1, 25)).containsExactly(PLAYER);
        BudgetOutcome first = budgets.creditNext(PLAYER, DAY_1);
        assertThat(first.kind()).isEqualTo(BudgetOutcome.Kind.CREDITED);
        assertThat(first.amount()).isEqualTo(200_000);
        assertThat(budgets.creditNext(PLAYER, DAY_1).kind()).isEqualTo(BudgetOutcome.Kind.NOTHING_DUE);
        assertThat(budgets.claimDue(null, DAY_1, 25)).isEmpty();

        assertThat(events.of(BudgetCreditRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.requestId()).isEqualTo(ResearchRequestIds.budget(PLAYER, DAY_1));
            assertThat(e.amount()).isEqualTo(200_000);
        });
    }

    @Test
    void anIdlePlayerCatchesUpAtMostSevenDays() {
        open.playerCreated(new PlayerCreatedFact(UUID.randomUUID(), NOW, PLAYER));
        budgets.creditNext(PLAYER, DAY_1);
        events.clear();
        LocalDate today = DAY_1.plusDays(30);

        assertThat(budgets.creditNext(PLAYER, today).kind()).isEqualTo(BudgetOutcome.Kind.SKIPPED);
        int credited = 0;
        while (budgets.creditNext(PLAYER, today).kind() == BudgetOutcome.Kind.CREDITED) {
            credited++;
        }
        assertThat(credited).isEqualTo(7);
        assertThat(events.of(BudgetCreditRequested.class)).extracting(BudgetCreditRequested::gameDay)
                .containsExactly(today.minusDays(6), today.minusDays(5), today.minusDays(4), today.minusDays(3),
                        today.minusDays(2), today.minusDays(1), today);
    }

    @Test
    void noBudgetBeforeTheGameClockStartsAndBusyCursorsAreSkipped() {
        clocks.save(GameClock.notStarted());
        assertThat(budgets.currentGameDay()).isEmpty();

        open.playerCreated(new PlayerCreatedFact(UUID.randomUUID(), NOW, PLAYER));
        cursors.locked.add(PLAYER);
        assertThat(budgets.creditNext(PLAYER, DAY_1).kind()).isEqualTo(BudgetOutcome.Kind.BUSY);
    }

    // --- Lab saga ----------------------------------------------------------------------------------

    @Test
    void aConversionDebitsTheRpThenCreditsTheCash() {
        LabConversion conversion = lab.convert(PLAYER, 400_000);

        assertThat(conversion.gameDay()).isEqualTo(DAY_1);
        assertThat(events.of(LabDebitRequested.class)).singleElement().satisfies(e ->
                assertThat(e.requestId()).isEqualTo(ResearchRequestIds.labDebit(conversion.id())));
        assertThat(answer(WalletAnswerCommand.Kind.DEBITED, conversion.debitRequestId(), PLAYER))
                .isEqualTo(Outcome.LAB_CREDIT_REQUESTED);
        assertThat(events.of(LabCreditRequested.class)).singleElement().satisfies(e ->
                assertThat(e.cash()).isEqualTo(conversion.cash()));
        assertThat(answer(WalletAnswerCommand.Kind.CREDITED, conversion.creditRequestId(), PLAYER))
                .isEqualTo(Outcome.LAB_COMPLETED);
        assertThat(getLab.conversion(PLAYER, conversion.id()).status()).isEqualTo(LabStatus.COMPLETED);

        LabView view = getLab.lab(PLAYER);
        assertThat(view.convertedToday()).isTrue();
        assertThatThrownBy(() -> lab.convert(PLAYER, 100_000)).isInstanceOf(LabLimitException.class)
                .hasFieldOrPropertyWithValue("code", "research.lab_limit");
    }

    @Test
    void aRejectedConversionDoesNotUseUpTheDay() {
        LabConversion conversion = lab.convert(PLAYER, 400_000);
        assertThat(answer(WalletAnswerCommand.Kind.DEBIT_REJECTED, conversion.debitRequestId(), PLAYER))
                .isEqualTo(Outcome.LAB_CANCELLED);
        assertThat(getLab.lab(PLAYER).convertedToday()).isFalse();
        assertThat(lab.convert(PLAYER, 100_000).status()).isEqualTo(LabStatus.PAYMENT_PENDING);
    }

    @Test
    void theLabLimitResetsOnTheNextGameDay() {
        lab.convert(PLAYER, 400_000);
        clock.advance(Duration.ofDays(1));
        assertThat(lab.convert(PLAYER, 400_000).gameDay()).isEqualTo(DAY_1.plusDays(1));
    }

    @Test
    void anOverdueConversionIsCancelledAndALateDebitRefunded() {
        LabConversion conversion = lab.convert(PLAYER, 400_000);
        clock.advance(TIMEOUT);
        assertThat(timeouts.claimOverdueConversions(null, 25)).containsExactly(conversion.id());
        assertThat(timeouts.cancelOverdueConversion(conversion.id())).isEqualTo(JobRowOutcome.APPLIED);

        assertThat(answer(WalletAnswerCommand.Kind.DEBITED, conversion.debitRequestId(), PLAYER))
                .isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(events.of(LabRefundRequested.class)).hasSize(1);
        assertThat(events.of(LabCreditRequested.class)).isEmpty();
    }

    @Test
    void anotherPlayersConversionIsNotFound() {
        LabConversion conversion = lab.convert(PLAYER, 400_000);
        assertThatThrownBy(() -> getLab.conversion(OTHER, conversion.id()))
                .isInstanceOf(LabConversionNotFoundException.class);
    }

    @Test
    void theLabRangeGrowsWithTheLabLevel() {
        assertThat(getLab.lab(PLAYER).maxRp()).isEqualTo(1_000_000);
        research("GEN-LAB-1");
        assertThat(getLab.lab(PLAYER).maxRp()).isEqualTo(2_000_000);
        assertThat(getLab.lab(PLAYER).minRp()).isEqualTo(100_000);
    }
}
