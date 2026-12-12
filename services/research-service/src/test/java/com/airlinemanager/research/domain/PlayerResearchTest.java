package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.event.ResearchPaymentRequested;
import com.airlinemanager.research.domain.event.ResearchRefundRequested;
import com.airlinemanager.research.domain.event.ResearchStarted;
import com.airlinemanager.research.domain.exception.ResearchAlreadyDoneException;
import com.airlinemanager.research.domain.exception.ResearchBusyException;
import com.airlinemanager.research.domain.exception.ResearchLockedException;
import com.airlinemanager.research.domain.exception.ResearchNotFoundException;
import com.airlinemanager.research.domain.model.DurationScale;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.ItemStatus;
import com.airlinemanager.research.domain.model.PaymentOutcome;
import com.airlinemanager.research.domain.model.PaymentStatus;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchProgress;
import com.airlinemanager.research.domain.model.ResearchRequestIds;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.StartOutcome;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.research.domain.Fixtures.NOW;
import static com.airlinemanager.research.domain.Fixtures.PLAYER;
import static com.airlinemanager.research.domain.Fixtures.briefTree;
import static com.airlinemanager.research.domain.Fixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayerResearchTest {

    static final DurationScale REAL = DurationScale.REAL;
    static final Duration TIMEOUT = Duration.ofMinutes(2);
    final ResearchTree tree = briefTree();
    final PlayerResearch research = PlayerResearch.open(PLAYER, NOW);

    /** Starts, pays and completes {@code items} in order. */
    PlayerResearch withDone(String... items) {
        Instant t = NOW;
        for (String item : items) {
            StartOutcome started = research.start(tree, id(item), REAL, t);
            if (started.requestId() != null) {
                research.confirmDebit(started.requestId(), tree, REAL, t);
            }
            t = t.plus(Duration.ofHours(4));
            assertThat(research.completeDue(tree, t)).as(item).isTrue();
        }
        research.pullDomainEvents();
        return research;
    }

    @Test
    void aPaidResearchWaitsForItsDebit() {
        StartOutcome outcome = research.start(tree, id("GEN-LAB-1"), REAL, NOW);

        RequestId expected = ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 1);
        assertThat(outcome).isEqualTo(new StartOutcome(id("GEN-LAB-1"), expected, ItemStatus.PAYMENT_PENDING));
        assertThat(research.statusOf(tree, tree.require(id("GEN-LAB-1")))).isEqualTo(ItemStatus.PAYMENT_PENDING);
        assertThat(research.pullDomainEvents()).singleElement().isInstanceOfSatisfying(ResearchPaymentRequested.class,
                e -> {
                    assertThat(e.requestId()).isEqualTo(expected);
                    assertThat(e.amount()).isEqualTo(500_000);
                    assertThat(e.playerId()).isEqualTo(PLAYER);
                });
    }

    @Test
    void theDebitStartsTheResearchForItsRealTimeDuration() {
        StartOutcome outcome = research.start(tree, id("GEN-LAB-1"), REAL, NOW);
        research.pullDomainEvents();
        Instant paidAt = NOW.plusSeconds(3);

        assertThat(research.confirmDebit(outcome.requestId(), tree, REAL, paidAt)).isEqualTo(PaymentOutcome.APPLIED);

        ResearchProgress running = research.active().orElseThrow();
        assertThat(running.status()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(running.completesAt()).isEqualTo(paidAt.plus(Duration.ofMinutes(5)));
        assertThat(research.pullDomainEvents()).singleElement().isInstanceOfSatisfying(ResearchStarted.class, e ->
                assertThat(e.completesAt()).isEqualTo(paidAt.plus(Duration.ofMinutes(5))));
        assertThat(research.confirmDebit(outcome.requestId(), tree, REAL, paidAt)).as("repeat")
                .isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(research.payment(outcome.requestId()).orElseThrow().status()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void theDurationDivisorShortensResearchButNeverBelowOneSecond() {
        StartOutcome outcome = research.start(tree, id("GEN-LAB-1"), new DurationScale(60), NOW);
        research.confirmDebit(outcome.requestId(), tree, new DurationScale(60), NOW);
        assertThat(research.active().orElseThrow().completesAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(new DurationScale(1000).apply(Duration.ofMinutes(5))).isEqualTo(Duration.ofSeconds(1));
        assertThatThrownBy(() -> new DurationScale(0)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void aRejectedDebitMakesTheResearchAvailableAgainAndARetryUsesANewRequestId() {
        StartOutcome first = research.start(tree, id("GEN-LAB-1"), REAL, NOW);

        assertThat(research.rejectDebit(first.requestId(), "wallet.insufficient_funds", NOW))
                .isEqualTo(PaymentOutcome.REJECTED);
        assertThat(research.statusOf(tree, tree.require(id("GEN-LAB-1")))).isEqualTo(ItemStatus.AVAILABLE);
        assertThat(research.active()).isEmpty();
        assertThat(research.rejectDebit(first.requestId(), "wallet.insufficient_funds", NOW)).as("repeat")
                .isEqualTo(PaymentOutcome.NO_CHANGE);

        StartOutcome second = research.start(tree, id("GEN-LAB-1"), REAL, NOW.plusSeconds(10));
        assertThat(second.requestId()).isEqualTo(ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 2))
                .isNotEqualTo(first.requestId());
        assertThat(research.payments()).extracting(p -> p.status())
                .containsExactly(PaymentStatus.REJECTED, PaymentStatus.PENDING);
    }

    @Test
    void anOverduePaymentIsCancelledAndALateDebitIsRefundedOnce() {
        StartOutcome outcome = research.start(tree, id("GEN-TEAM-1"), REAL, NOW);
        research.pullDomainEvents();

        assertThat(research.cancelOverduePayment(NOW.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).as("not yet").isFalse();
        assertThat(research.hasPaymentOverdue(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(research.cancelOverduePayment(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(research.statusOf(tree, tree.require(id("GEN-TEAM-1")))).isEqualTo(ItemStatus.AVAILABLE);
        assertThat(research.pullDomainEvents()).isEmpty();

        assertThat(research.confirmDebit(outcome.requestId(), tree, REAL, NOW.plus(Duration.ofMinutes(3))))
                .isEqualTo(PaymentOutcome.REFUND_REQUESTED);
        List<DomainEvent> events = research.pullDomainEvents();
        assertThat(events).singleElement().isInstanceOfSatisfying(ResearchRefundRequested.class, e -> {
            assertThat(e.amount()).isEqualTo(300_000);
            assertThat(e.refundRequestId()).isEqualTo(ResearchRequestIds.purchaseRefund(PLAYER, id("GEN-TEAM-1"), 1));
        });
        assertThat(research.confirmDebit(outcome.requestId(), tree, REAL, NOW.plus(Duration.ofMinutes(4))))
                .isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(research.pullDomainEvents()).isEmpty();
        assertThat(research.statusOf(tree, tree.require(id("GEN-TEAM-1")))).as("a refund does not start it")
                .isEqualTo(ItemStatus.AVAILABLE);
    }

    @Test
    void aLateDebitOfAnOlderAttemptIsRefundedEvenAfterARetry() {
        StartOutcome first = research.start(tree, id("GEN-TEAM-1"), REAL, NOW);
        research.cancelOverduePayment(NOW.plus(TIMEOUT), TIMEOUT);
        StartOutcome second = research.start(tree, id("GEN-TEAM-1"), REAL, NOW.plus(TIMEOUT));
        research.pullDomainEvents();

        assertThat(research.confirmDebit(first.requestId(), tree, REAL, NOW.plus(TIMEOUT).plusSeconds(1)))
                .isEqualTo(PaymentOutcome.REFUND_REQUESTED);
        assertThat(research.active().orElseThrow().requestId()).as("the retry still waits").isEqualTo(second.requestId());
        assertThat(research.confirmDebit(second.requestId(), tree, REAL, NOW.plus(TIMEOUT).plusSeconds(2)))
                .isEqualTo(PaymentOutcome.APPLIED);
    }

    @Test
    void onlyOneResearchIsActiveAtATime() {
        research.start(tree, id("GEN-LAB-1"), REAL, NOW);
        assertThatThrownBy(() -> research.start(tree, id("GEN-TEAM-1"), REAL, NOW))
                .isInstanceOf(ResearchBusyException.class).hasFieldOrPropertyWithValue("code", "research.busy");
        assertThatThrownBy(() -> research.start(tree, id("GEN-LAB-1"), REAL, NOW))
                .as("the same one again").isInstanceOf(ResearchBusyException.class);
    }

    @Test
    void lockedDoneAndUnknownResearchesCannotStart() {
        assertThatThrownBy(() -> research.start(tree, id("GEN-LAB-2"), REAL, NOW))
                .isInstanceOf(ResearchLockedException.class).hasFieldOrPropertyWithValue("code", "research.locked");
        assertThatThrownBy(() -> research.start(tree, id("GEN-LAB-7"), REAL, NOW))
                .isInstanceOf(ResearchNotFoundException.class);
        withDone("GEN-LAB-1");
        assertThatThrownBy(() -> research.start(tree, id("GEN-LAB-1"), REAL, NOW))
                .isInstanceOf(ResearchAlreadyDoneException.class)
                .hasFieldOrPropertyWithValue("code", "research.already_done");
    }

    @Test
    void completionPublishesTheEffectsWithTotals() {
        withDone("GEN-TEAM-1", "GEN-LAB-1", "GEN-OFFICE-1");
        StartOutcome team2 = research.start(tree, id("GEN-TEAM-2"), REAL, NOW);
        research.confirmDebit(team2.requestId(), tree, REAL, NOW);
        research.pullDomainEvents();

        assertThat(research.completeDue(tree, NOW.plus(Duration.ofMinutes(19)))).as("not due").isFalse();
        Instant due = NOW.plus(Duration.ofMinutes(20));
        assertThat(research.hasCompletionDue(due)).isTrue();
        assertThat(research.completeDue(tree, due)).isTrue();

        assertThat(research.pullDomainEvents()).singleElement().isInstanceOfSatisfying(ResearchCompleted.class, e -> {
            assertThat(e.researchId()).isEqualTo(id("GEN-TEAM-2"));
            assertThat(e.track()).isEqualTo(Track.GENERAL);
            assertThat(e.level()).isEqualTo(2);
            assertThat(e.completedAt()).isEqualTo(due);
            assertThat(e.effects()).containsExactly(Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 20L));
        });
        assertThat(research.statusOf(tree, tree.require(id("GEN-TEAM-2")))).isEqualTo(ItemStatus.DONE);
        assertThat(research.totals(tree).auditDiscountPercent()).isEqualTo(20);
        assertThat(research.completeDue(tree, due.plusSeconds(60))).as("once").isFalse();
    }

    @Test
    void aFreeBonusRunsAtOnceWithoutAPayment() {
        withDone("GEN-BANK-1", "GEN-LAB-1", "GEN-TEAM-1", "GEN-OFFICE-1", "GEN-CARGO-1");
        StartOutcome bonus = research.start(tree, id("GEN-BONUS-1"), REAL, NOW);

        assertThat(bonus).isEqualTo(new StartOutcome(id("GEN-BONUS-1"), null, ItemStatus.IN_PROGRESS));
        assertThat(research.pullDomainEvents()).singleElement().isInstanceOf(ResearchStarted.class);
        assertThat(research.attemptsOf(id("GEN-BONUS-1"))).isZero();
        assertThat(research.completeDue(tree, NOW.plus(Duration.ofMinutes(1)))).isTrue();
        assertThat(research.pullDomainEvents()).singleElement().isInstanceOfSatisfying(ResearchCompleted.class, e ->
                assertThat(e.effects()).containsExactly(Effect.of(EffectKind.CHARACTERISTIC_POINTS, null, 50L)));
        assertThat(research.totals(tree).characteristicPoints()).isEqualTo(50);
    }

    @Test
    void aWalletAnswerOfAnotherRequestIsAnError() {
        assertThatThrownBy(() -> research.confirmDebit(RequestId.newId(), tree, REAL, NOW))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", PlayerResearch.REQUEST_MISMATCH);
    }

    @Test
    void restoreChecksOneActiveResearch() {
        ResearchProgress a = new ResearchProgress(id("GEN-LAB-1"), ItemStatus.IN_PROGRESS, 0, null, NOW, NOW, NOW, null);
        ResearchProgress b = new ResearchProgress(id("GEN-TEAM-1"), ItemStatus.IN_PROGRESS, 0, null, NOW, NOW, NOW, null);
        assertThatThrownBy(() -> PlayerResearch.restore(PLAYER, NOW, List.of(a, b), List.of()))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new ResearchProgress(id("GEN-LAB-1"), ItemStatus.AVAILABLE, 0, null, NOW, null, null,
                null)).isInstanceOf(InvariantViolationException.class);
    }
}
