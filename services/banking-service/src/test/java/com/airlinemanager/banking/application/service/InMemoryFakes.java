package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.application.port.out.MarketForecasts;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.ProcessedEvents;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankFixtures;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.GameClock;
import com.airlinemanager.banking.domain.model.Installment;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanStatus;
import com.airlinemanager.banking.domain.model.PaymentKind;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.Repayment;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory adapters for application tests: no Spring, no database. */
final class InMemoryFakes {

    private InMemoryFakes() {
    }

    static final class Catalogue implements BankCatalogue {
        @Override
        public List<Bank> findAll() {
            return BankFixtures.ALL;
        }

        @Override
        public Optional<Bank> findById(BankId id) {
            return BankFixtures.ALL.stream().filter(b -> b.id().equals(id)).findFirst();
        }
    }

    static final class Unlocked implements UnlockedBanks {
        final Map<PlayerId, Set<BankId>> rows = new HashMap<>();

        @Override
        public Set<BankId> findByPlayer(PlayerId playerId) {
            return Set.copyOf(rows.getOrDefault(playerId, Set.of()));
        }

        @Override
        public boolean unlock(PlayerId playerId, BankId bankId, String researchId, Instant unlockedAt) {
            return rows.computeIfAbsent(playerId, p -> new HashSet<>()).add(bankId);
        }
    }

    /**
     * Stores snapshots (restored copies), so a test sees only what a service saved. {@code busy} loans are
     * "locked elsewhere" for the SKIP LOCKED reads.
     */
    static final class Loans implements LoanRepository {
        final Map<LoanId, Loan> rows = new LinkedHashMap<>();
        final Set<LoanId> busy = new HashSet<>();
        final List<PlayerId> playerLocks = new ArrayList<>();

        @Override
        public void lockPlayer(PlayerId playerId) {
            playerLocks.add(playerId);
        }

        @Override
        public void insert(Loan loan) {
            if (rows.containsKey(loan.id())) {
                throw new IllegalStateException("duplicate key " + loan.id());
            }
            rows.put(loan.id(), copy(loan));
        }

        @Override
        public void save(Loan loan) {
            if (!rows.containsKey(loan.id())) {
                throw new IllegalStateException("no row " + loan.id());
            }
            rows.put(loan.id(), copy(loan));
        }

        @Override
        public Optional<Loan> findById(LoanId loanId) {
            return Optional.ofNullable(rows.get(loanId)).map(Loans::copy);
        }

        @Override
        public Optional<Loan> findByIdForUpdate(LoanId loanId) {
            return findById(loanId);
        }

        @Override
        public Optional<Loan> findByIdForUpdateSkipLocked(LoanId loanId) {
            return busy.contains(loanId) ? Optional.empty() : findById(loanId);
        }

        @Override
        public List<Loan> findByPlayer(PlayerId playerId) {
            return rows.values().stream().filter(l -> l.isOwnedBy(playerId))
                    .sorted(Comparator.comparing(Loan::requestedAt).reversed()).map(Loans::copy).toList();
        }

        @Override
        public Optional<LoanId> findLoanIdByRequestId(RequestId requestId) {
            return rows.values().stream().filter(l -> l.ownsRequest(requestId)).map(Loan::id).findFirst();
        }

        @Override
        public List<LoanId> claimDueSkipLocked(LoanId after, Instant gameNow, int limit) {
            return rows.values().stream()
                    .filter(l -> l.status() == LoanStatus.ACTIVE && l.pendingKind().isEmpty()
                            && !l.nextAttemptAt().orElseThrow().isAfter(gameNow))
                    .map(Loan::id).filter(id -> !busy.contains(id))
                    .filter(id -> after == null || id.value().compareTo(after.value()) > 0)
                    .sorted(Comparator.comparing(LoanId::value)).limit(limit).toList();
        }

        @Override
        public List<Loan> findPaymentOverdueForUpdateSkipLocked(Instant cutoff, int maxResends, int limit) {
            return rows.values().stream()
                    .filter(l -> l.pendingKind().isPresent() && !l.pendingSince().orElseThrow().isAfter(cutoff))
                    .filter(l -> l.pendingKind().get() != PaymentKind.DISBURSEMENT || l.disbursementResends() < maxResends)
                    .filter(l -> !busy.contains(l.id())).limit(limit).map(Loans::copy).toList();
        }

        Loan get(LoanId id) {
            return copy(rows.get(id));
        }

        static Loan copy(Loan l) {
            List<Installment> installments = l.installments().stream().map(i -> Installment.restore(i.number(),
                    i.requestId(), i.amount(), i.dueAt(), i.requestedAt(), i.penalty(), i.status(),
                    i.resolvedAt().orElse(null), i.refundRequestId().orElse(null))).toList();
            List<Repayment> repayments = l.repayments().stream().map(r -> Repayment.restore(r.number(), r.requestId(),
                    r.amount(), r.full(), r.requestedAt(), r.status(), r.cancelReason().orElse(null),
                    r.resolvedAt().orElse(null), r.refundRequestId().orElse(null))).toList();
            Loan restored = Loan.restore(l.id(), l.playerId(), l.bankId(), l.principal(), l.annualRateBp(), l.charges(),
                    l.total(), l.termWeeks(), l.disburseRequestId(), l.requestedAt(), l.status(), l.weeklyPayment(),
                    l.remaining(), l.weeksLeft(), l.consecutiveMisses(), l.disbursementResends(),
                    l.disbursedAt().orElse(null), l.scheduledDueAt().orElse(null), l.nextAttemptAt().orElse(null),
                    l.closedAt().orElse(null), l.defaultedAt().orElse(null), l.pendingRequestId().orElse(null),
                    l.pendingKind().orElse(null), l.pendingSince().orElse(null), installments, repayments);
            MarketForecast f = l.forecast().map(InMemoryFakes::copy).orElse(null);
            return Loan.restore(restored, l.kind(), f);
        }
    }

    static MarketForecast copy(MarketForecast f) {
        return MarketForecast.restore(f.loanId(), f.playerId(), f.forecastGameDay(), f.forecast(),
                f.actual().orElse(null), f.scoreChange().orElse(null), f.judgedAt().orElse(null));
    }

    /** Round 12: rating rows; {@code locks} records lock order with {@link #lockLog}. */
    static final class Ratings implements CreditRatings {
        final Map<PlayerId, CreditRating> rows = new HashMap<>();
        final List<String> lockLog;

        Ratings(List<String> lockLog) {
            this.lockLog = lockLog;
        }

        @Override
        public CreditRating lockOrCreate(PlayerId playerId, Instant now) {
            lockLog.add("rating:" + playerId);
            rows.putIfAbsent(playerId, CreditRating.start(playerId, now));
            return copy(rows.get(playerId));
        }

        @Override
        public Optional<CreditRating> find(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId)).map(Ratings::copy);
        }

        @Override
        public void save(CreditRating rating) {
            rows.put(rating.playerId(), copy(rating));
        }

        static CreditRating copy(CreditRating r) {
            return CreditRating.restore(r.playerId(), r.score(), r.updatedAt());
        }
    }

    /**
     * Round 12: the judgement side of forecast rows, sharing the rows of {@link Loans} (the forecast is inserted
     * with its loan). Judgements are kept here, keyed by loan id, and merged into reads.
     */
    static final class Forecasts implements MarketForecasts {
        final Loans loans;
        final Map<LoanId, MarketForecast> judged = new HashMap<>();
        final List<String> lockLog;

        Forecasts(Loans loans, List<String> lockLog) {
            this.loans = loans;
            this.lockLog = lockLog;
        }

        private List<MarketForecast> all() {
            return loans.rows.values().stream().flatMap(l -> l.forecast().stream())
                    .map(f -> copy(judged.getOrDefault(f.loanId(), f))).toList();
        }

        @Override
        public Optional<MarketForecast> findPending(PlayerId playerId) {
            return all().stream().filter(f -> f.playerId().equals(playerId) && !f.isJudged()).findFirst();
        }

        @Override
        public List<MarketForecast> findDueUnjudgedForUpdate(PlayerId playerId, java.time.LocalDate gameDay) {
            lockLog.add("forecasts:" + playerId);
            return all().stream().filter(f -> f.playerId().equals(playerId) && !f.isJudged() && f.isDueBy(gameDay))
                    .sorted(Comparator.comparing(f -> f.loanId().value())).toList();
        }

        @Override
        public boolean saveJudgement(MarketForecast forecast) {
            MarketForecast current = judged.get(forecast.loanId());
            if (current != null && current.isJudged()) {
                return false;
            }
            judged.put(forecast.loanId(), copy(forecast));
            return true;
        }

        @Override
        public List<MarketForecast> findByPlayer(PlayerId playerId) {
            return all().stream().filter(f -> f.playerId().equals(playerId)).toList();
        }
    }

    /** Round 12: the structural profit replica. */
    static final class Profits implements StructuralProfits {
        final Map<String, Long> rows = new HashMap<>();

        @Override
        public boolean insertIfAbsent(PlayerId playerId, java.time.LocalDate gameDay, long structuralProfit) {
            return rows.putIfAbsent(playerId + "|" + gameDay, structuralProfit) == null;
        }

        @Override
        public Optional<Long> find(PlayerId playerId, java.time.LocalDate gameDay) {
            return Optional.ofNullable(rows.get(playerId + "|" + gameDay));
        }

        @Override
        public boolean anyBetween(PlayerId playerId, java.time.LocalDate from, java.time.LocalDate to) {
            for (java.time.LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                if (rows.containsKey(playerId + "|" + d)) {
                    return true;
                }
            }
            return false;
        }
    }

    static final class Clocks implements GameClockRepository {
        GameClock clock;

        Clocks(GameClock clock) {
            this.clock = clock;
        }

        @Override
        public Optional<GameClock> find() {
            return Optional.ofNullable(clock);
        }

        @Override
        public void lockForProjection() {
        }

        @Override
        public void save(GameClock clock) {
            this.clock = clock;
        }
    }

    static final class Inbox implements ProcessedEvents {
        final Set<UUID> seen = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return seen.add(eventId);
        }
    }

    static final class Events implements DomainEventPublisher {
        final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }

        <T extends DomainEvent> List<T> of(Class<T> type) {
            return published.stream().filter(type::isInstance).map(type::cast).toList();
        }

        void clear() {
            published.clear();
        }
    }

    static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
