package com.airlinemanager.research.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.BudgetOutcome;
import com.airlinemanager.research.application.port.in.CreditDailyBudgetsUseCase;
import com.airlinemanager.research.application.port.out.GameClockRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.application.port.out.ResearchCursors;
import com.airlinemanager.research.domain.model.BudgetStep;
import com.airlinemanager.research.domain.model.DailyBudget;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchCursor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Credits daily R$ budgets (ADR 0026). Each {@link #creditNext} is one mini transaction for one player
 * and one step: the player's cursor {@code FOR UPDATE SKIP LOCKED} (held elsewhere: {@code BUSY}), the
 * domain decides (re-check), then either the days beyond the catch-up limit are skipped or the next day
 * is credited: {@code wallet.CreditRequested(RESEARCH_POINTS, "research.budget")} with the deterministic
 * request id of {@code research:<playerId>:<gameDay>} goes to the outbox and the cursor moves. The Lab
 * level is a plain read of the player's profile. Only the cursor row is locked.
 */
public class BudgetService implements CreditDailyBudgetsUseCase {

    private final ResearchCursors cursors;
    private final PlayerResearchRepository researches;
    private final ResearchCatalogue catalogue;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final DailyBudget budget;
    private final Clock clock;
    private final int catchUpDays;

    public BudgetService(ResearchCursors cursors, PlayerResearchRepository researches, ResearchCatalogue catalogue,
                         GameClockRepository clocks, DomainEventPublisher eventPublisher, DailyBudget budget,
                         Clock clock, int catchUpDays) {
        if (catchUpDays < 1) {
            throw new IllegalArgumentException("The catch-up limit is at least one game day");
        }
        this.cursors = cursors;
        this.researches = researches;
        this.catalogue = catalogue;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.budget = budget;
        this.clock = clock;
        this.catchUpDays = catchUpDays;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalDate> currentGameDay() {
        return GameDays.today(clocks, clock);
    }

    @Override
    @Transactional
    public List<PlayerId> claimDue(PlayerId after, LocalDate today, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        return cursors.claimDueSkipLocked(after, today, limit);
    }

    @Override
    @Transactional
    public BudgetOutcome creditNext(PlayerId playerId, LocalDate today) {
        Optional<ResearchCursor> locked = cursors.findForUpdateSkipLocked(playerId);
        if (locked.isEmpty()) {
            return BudgetOutcome.of(BudgetOutcome.Kind.BUSY);
        }
        ResearchCursor cursor = locked.get();
        return switch (cursor.nextStep(today, catchUpDays)) {
            case BudgetStep.NothingDue n -> BudgetOutcome.of(BudgetOutcome.Kind.NOTHING_DUE);
            case BudgetStep.Skip skip -> {
                cursors.save(cursor.skippedThrough(skip.to()));
                yield new BudgetOutcome(BudgetOutcome.Kind.SKIPPED, skip.from(), skip.to(), 0);
            }
            case BudgetStep.Credit credit -> {
                int labLevel = researches.find(playerId).map(r -> r.totals(catalogue.tree()).labLevel()).orElse(0);
                long amount = budget.amount(labLevel);
                ResearchCursor.Credited credited = cursor.credit(credit.day(), amount, clock.instant());
                cursors.save(credited.cursor());
                eventPublisher.publish(List.of(credited.request()));
                yield new BudgetOutcome(BudgetOutcome.Kind.CREDITED, credit.day(), credit.day(), amount);
            }
        };
    }
}
