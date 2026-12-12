package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.event.ResearchPaymentRequested;
import com.airlinemanager.research.domain.event.ResearchRefundRequested;
import com.airlinemanager.research.domain.event.ResearchStarted;
import com.airlinemanager.research.domain.exception.ResearchAlreadyDoneException;
import com.airlinemanager.research.domain.exception.ResearchBusyException;
import com.airlinemanager.research.domain.exception.ResearchLockedException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One player's research (ADR 0026): which items are paid for, running and done, and every R$ debit
 * asked for them. The purchase saga:
 *
 * <pre>
 * start ─► PAYMENT_PENDING ──confirmDebit──► IN_PROGRESS ──completeDue (job)──► DONE (ResearchCompleted)
 *               ├──rejectDebit───────────► AVAILABLE again (payment REJECTED)
 *               └──cancelOverduePayment──► AVAILABLE again (payment TIMED_OUT) ──late confirmDebit──► refund, once
 * start (free item) ─────────────────────► IN_PROGRESS
 * </pre>
 *
 * At most one item is {@code PAYMENT_PENDING} or {@code IN_PROGRESS} at a time (the row lock of this
 * aggregate, and a partial unique index as backstop).
 */
public final class PlayerResearch extends AggregateRoot<PlayerId> {

    public static final String INVALID = "research.invalid_player_research";
    public static final String REQUEST_MISMATCH = "research.request_mismatch";

    private final PlayerId playerId;
    private final Instant createdAt;
    private final Map<ResearchId, ResearchProgress> progress;
    private final List<ResearchPayment> payments;

    private PlayerResearch(PlayerId playerId, Instant createdAt, Collection<ResearchProgress> progress,
                           Collection<ResearchPayment> payments) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.createdAt = Preconditions.requireNonNull(createdAt, INVALID, "createdAt is required");
        this.progress = new LinkedHashMap<>();
        for (ResearchProgress p : Preconditions.requireNonNull(progress, INVALID, "progress is required")) {
            Preconditions.require(this.progress.put(p.researchId(), p) == null, INVALID,
                    "Duplicate progress of " + p.researchId());
        }
        Preconditions.require(this.progress.values().stream().filter(p -> p.status().isActive()).count() <= 1,
                INVALID, "At most one research is active");
        this.payments = new ArrayList<>(Preconditions.requireNonNull(payments, INVALID, "payments are required"));
    }

    /** A new profile: nothing researched yet. Records no event. */
    public static PlayerResearch open(PlayerId playerId, Instant now) {
        return new PlayerResearch(playerId, now, List.of(), List.of());
    }

    /** Rehydrates from persistence. Records no events. */
    public static PlayerResearch restore(PlayerId playerId, Instant createdAt, Collection<ResearchProgress> progress,
                                         Collection<ResearchPayment> payments) {
        return new PlayerResearch(playerId, createdAt, progress, payments);
    }

    // --- queries ---------------------------------------------------------------------------------

    public Set<ResearchId> done() {
        Set<ResearchId> done = new LinkedHashSet<>();
        progress.values().stream().filter(p -> p.status() == ItemStatus.DONE).forEach(p -> done.add(p.researchId()));
        return done;
    }

    public Optional<ResearchProgress> active() {
        return progress.values().stream().filter(p -> p.status().isActive()).findFirst();
    }

    public Optional<ResearchProgress> progressOf(ResearchId id) {
        return Optional.ofNullable(progress.get(id));
    }

    public ItemStatus statusOf(ResearchTree tree, ResearchItem item) {
        ResearchProgress p = progress.get(item.id());
        if (p != null) {
            return p.status();
        }
        return tree.isUnlocked(item, done()) ? ItemStatus.AVAILABLE : ItemStatus.LOCKED;
    }

    public ResearchTotals totals(ResearchTree tree) {
        return tree.totals(done());
    }

    public boolean hasCompletionDue(Instant now) {
        return active().filter(p -> p.isDueAt(now)).isPresent();
    }

    public boolean hasPaymentOverdue(Instant now, Duration timeout) {
        return active().filter(p -> isOverdue(p, now, timeout)).isPresent();
    }

    public int attemptsOf(ResearchId id) {
        return (int) payments.stream().filter(p -> p.researchId().equals(id)).count();
    }

    public Optional<ResearchPayment> payment(RequestId requestId) {
        return payments.stream().filter(p -> p.requestId().equals(requestId)).findFirst();
    }

    // --- commands --------------------------------------------------------------------------------

    /**
     * Starts {@code id}: a paid item waits for its R$ debit ({@code research.purchase}); a free item runs
     * at once.
     *
     * @throws com.airlinemanager.research.domain.exception.ResearchNotFoundException not in the tree
     * @throws ResearchAlreadyDoneException already done
     * @throws ResearchBusyException        another (or this) research is pending or running
     * @throws ResearchLockedException      prerequisites missing
     */
    public StartOutcome start(ResearchTree tree, ResearchId id, DurationScale scale, Instant now) {
        ResearchItem item = tree.require(id);
        ResearchProgress existing = progress.get(id);
        if (existing != null && existing.status() == ItemStatus.DONE) {
            throw new ResearchAlreadyDoneException(id);
        }
        Optional<ResearchProgress> active = active();
        if (active.isPresent()) {
            throw new ResearchBusyException(active.get().researchId());
        }
        if (!tree.isUnlocked(item, done())) {
            throw new ResearchLockedException(id);
        }
        if (item.isFree()) {
            Instant completesAt = now.plus(scale.apply(item.duration()));
            progress.put(id, ResearchProgress.startedFree(id, now, completesAt));
            registerEvent(new ResearchStarted(UUID.randomUUID(), now, playerId, id, now, completesAt));
            return new StartOutcome(id, null, ItemStatus.IN_PROGRESS);
        }
        int attempt = attemptsOf(id) + 1;
        RequestId requestId = ResearchRequestIds.purchase(playerId, id, attempt);
        payments.add(ResearchPayment.pending(requestId, id, attempt, item.cost(), now));
        progress.put(id, ResearchProgress.paymentPending(id, item.cost(), requestId, now));
        registerEvent(new ResearchPaymentRequested(UUID.randomUUID(), now, playerId, id, requestId, item.cost()));
        return new StartOutcome(id, requestId, ItemStatus.PAYMENT_PENDING);
    }

    /**
     * The wallet took the R$. A pending payment starts its research (real-time duration from now); a
     * timed-out one is refunded once ({@code research.refund}); anything else changes nothing.
     */
    public PaymentOutcome confirmDebit(RequestId requestId, ResearchTree tree, DurationScale scale, Instant now) {
        int index = requirePaymentIndex(requestId);
        ResearchPayment payment = payments.get(index);
        return switch (payment.status()) {
            case PENDING -> {
                ResearchProgress pending = progress.get(payment.researchId());
                if (pending == null || pending.status() != ItemStatus.PAYMENT_PENDING
                        || !requestId.equals(pending.requestId())) {
                    throw new InvariantViolationException(INVALID,
                            "Pending payment " + requestId + " has no pending research");
                }
                payments.set(index, payment.resolved(PaymentStatus.PAID, now));
                ResearchItem item = tree.require(payment.researchId());
                Instant completesAt = now.plus(scale.apply(item.duration()));
                progress.put(item.id(), pending.started(now, completesAt));
                registerEvent(new ResearchStarted(UUID.randomUUID(), now, playerId, item.id(), now, completesAt));
                yield PaymentOutcome.APPLIED;
            }
            case TIMED_OUT -> {
                if (payment.refundRequestId() != null) {
                    yield PaymentOutcome.NO_CHANGE;
                }
                RequestId refund = ResearchRequestIds.purchaseRefund(playerId, payment.researchId(), payment.attempt());
                payments.set(index, payment.refunded(refund));
                registerEvent(new ResearchRefundRequested(UUID.randomUUID(), now, playerId, payment.researchId(),
                        refund, payment.amount()));
                yield PaymentOutcome.REFUND_REQUESTED;
            }
            case PAID, REJECTED -> PaymentOutcome.NO_CHANGE;
        };
    }

    /** The wallet refused the R$: a pending payment's research is AVAILABLE again; otherwise nothing changes. */
    public PaymentOutcome rejectDebit(RequestId requestId, String reason, Instant now) {
        Preconditions.requireNonBlank(reason, INVALID, "A rejection reason is required");
        int index = requirePaymentIndex(requestId);
        ResearchPayment payment = payments.get(index);
        if (payment.status() != PaymentStatus.PENDING) {
            return PaymentOutcome.NO_CHANGE;
        }
        payments.set(index, payment.resolved(PaymentStatus.REJECTED, now));
        dropPending(payment);
        return PaymentOutcome.REJECTED;
    }

    /** Gives up on a debit with no answer after {@code timeout}: the research is AVAILABLE again. */
    public boolean cancelOverduePayment(Instant now, Duration timeout) {
        Optional<ResearchProgress> overdue = active().filter(p -> isOverdue(p, now, timeout));
        if (overdue.isEmpty()) {
            return false;
        }
        int index = requirePaymentIndex(overdue.get().requestId());
        ResearchPayment payment = payments.get(index);
        payments.set(index, payment.resolved(PaymentStatus.TIMED_OUT, now));
        dropPending(payment);
        return true;
    }

    /** Completes the running research if it is due: DONE, {@code ResearchCompleted} with its effects. */
    public boolean completeDue(ResearchTree tree, Instant now) {
        Optional<ResearchProgress> due = active().filter(p -> p.isDueAt(now));
        if (due.isEmpty()) {
            return false;
        }
        ResearchItem item = tree.require(due.get().researchId());
        progress.put(item.id(), due.get().done(now));
        List<Effect> effects = tree.effectsOnCompletion(item, done());
        registerEvent(new ResearchCompleted(UUID.randomUUID(), now, playerId, item.id(), item.track(), item.level(),
                now, effects));
        return true;
    }

    private void dropPending(ResearchPayment payment) {
        ResearchProgress pending = progress.get(payment.researchId());
        if (pending != null && pending.status() == ItemStatus.PAYMENT_PENDING
                && payment.requestId().equals(pending.requestId())) {
            progress.remove(payment.researchId());
        }
    }

    private static boolean isOverdue(ResearchProgress p, Instant now, Duration timeout) {
        return p.status() == ItemStatus.PAYMENT_PENDING && !p.requestedAt().plus(timeout).isAfter(now);
    }

    private int requirePaymentIndex(RequestId requestId) {
        Preconditions.requireNonNull(requestId, REQUEST_MISMATCH, "requestId is required");
        for (int i = 0; i < payments.size(); i++) {
            if (payments.get(i).requestId().equals(requestId)) {
                return i;
            }
        }
        throw new InvariantViolationException(REQUEST_MISMATCH,
                "Request " + requestId + " is not a research payment of player " + playerId);
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public Instant createdAt() { return createdAt; }
    public List<ResearchProgress> progress() { return List.copyOf(progress.values()); }
    public List<ResearchPayment> payments() { return List.copyOf(payments); }
}
