package com.airlinemanager.banking.adapter.out.persistence;

import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.Installment;
import com.airlinemanager.banking.domain.model.InstallmentStatus;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanKind;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.LoanStatus;
import com.airlinemanager.banking.domain.model.PaymentKind;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RepaymentStatus;
import com.airlinemanager.banking.domain.model.Repayment;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

/**
 * Maps {@link Loan} with its installments and repayments. Lock sites (ADR 0019): {@link #lockPlayer}
 * (advisory xact lock {@value #PLAYER_LOCK}), the loan row ({@code findByIdForUpdate},
 * {@code findByIdForUpdateSkipLocked}) and the two job claims ({@code FOR UPDATE SKIP LOCKED}). Child rows
 * are written only under the loan row lock.
 */
@Repository
class LoanPersistenceAdapter implements LoanRepository {

    static final String PLAYER_LOCK = "banking.player";
    /** The smallest UUID: "from the start" for the keyset claim. */
    static final UUID BEFORE_ALL = new UUID(0, 0);

    private final LoanSpringDataRepository repository;
    private final MarketForecastSpringDataRepository forecasts;
    private final EntityManager entityManager;

    LoanPersistenceAdapter(LoanSpringDataRepository repository, MarketForecastSpringDataRepository forecasts,
                           EntityManager entityManager) {
        this.repository = repository;
        this.forecasts = forecasts;
        this.entityManager = entityManager;
    }

    @Override
    public void lockPlayer(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(PLAYER_LOCK, playerId.toString()));
    }

    @Override
    public void insert(Loan loan) {
        LoanJpaEntity entity = LoanJpaEntity.newRow(loan.id().value(), loan.playerId().value(), loan.bankId().code(),
                loan.principal(), loan.annualRateBp(), loan.charges(), loan.total(), loan.termWeeks(),
                loan.disburseRequestId().value(), loan.requestedAt()).withKind(loan.kind().name());
        apply(entity, loan);
        repository.saveAndFlush(entity);
        // Round 12: a market loan's forecast row is new with the loan (its write-once columns; ADR 0042).
        loan.forecast().ifPresent(f -> forecasts.saveAndFlush(MarketForecastJpaEntity.newRow(f.loanId().value(),
                f.playerId().value(), f.forecastGameDay(), f.forecast())));
    }

    /**
     * The loan was loaded in this transaction, so its row is managed: the changes and new child rows are
     * written by a flush (cascade persist of the children). No {@code merge}: merging a managed parent would
     * copy new children and then meet the originals at flush.
     */
    @Override
    public void save(Loan loan) {
        LoanJpaEntity entity = repository.findById(loan.id().value())
                .orElseThrow(() -> new IllegalStateException("No loan " + loan.id()));
        apply(entity, loan);
        entityManager.flush();
    }

    @Override
    public Optional<Loan> findById(LoanId loanId) {
        return repository.findById(loanId.value()).map(this::withForecast);
    }

    @Override
    public Optional<Loan> findByIdForUpdate(LoanId loanId) {
        return repository.findByIdForUpdate(loanId.value()).map(this::withForecast);
    }

    @Override
    public Optional<Loan> findByIdForUpdateSkipLocked(LoanId loanId) {
        return repository.findByIdForUpdateSkipLocked(loanId.value()).map(this::withForecast);
    }

    /** The player's loans with the forecasts of their market loans (one more query, by loan id). */
    @Override
    public List<Loan> findByPlayer(PlayerId playerId) {
        List<LoanJpaEntity> rows = repository.findByPlayerIdOrderByRequestedAtDescLoanIdDesc(playerId.value());
        List<UUID> market = rows.stream().filter(r -> LoanKind.MARKET.name().equals(r.getKind()))
                .map(LoanJpaEntity::getId).toList();
        Map<UUID, MarketForecast> byLoan = market.isEmpty() ? Map.of()
                : forecasts.findByLoanIdIn(market).stream().map(MarketForecastPersistenceAdapter::toDomain)
                        .collect(Collectors.toMap(f -> f.loanId().value(), f -> f));
        return rows.stream().map(r -> withKind(r, byLoan.get(r.getId()))).toList();
    }

    /** Native: one statement over the three places a request id can live (all three are unique). */
    @Override
    public Optional<LoanId> findLoanIdByRequestId(RequestId requestId) {
        List<?> rows = entityManager.createNativeQuery(
                        "SELECT loan_id FROM loan WHERE disburse_request_id = :id"
                                + " UNION ALL SELECT loan_id FROM installment WHERE request_id = :id"
                                + " UNION ALL SELECT loan_id FROM repayment WHERE request_id = :id LIMIT 1")
                .setParameter("id", requestId.value())
                .getResultList();
        return rows.stream().findFirst().map(r -> new LoanId(r instanceof UUID u ? u : UUID.fromString(r.toString())));
    }

    @Override
    public List<LoanId> claimDueSkipLocked(LoanId after, Instant gameNow, int limit) {
        return repository.claimDueSkipLocked(after == null ? BEFORE_ALL : after.value(), gameNow, limit).stream()
                .map(LoanId::new).toList();
    }

    @Override
    public List<Loan> findPaymentOverdueForUpdateSkipLocked(Instant cutoff, int maxDisbursementResends, int limit) {
        return repository.findPaymentOverdueForUpdateSkipLocked(cutoff, maxDisbursementResends, limit).stream()
                .map(this::withForecast).toList();
    }

    // --- mapping -------------------------------------------------------------------------------------

    /** A market loan's forecast is read (plain, never locked here: judging locks it after the rating row). */
    private Loan withForecast(LoanJpaEntity e) {
        MarketForecast forecast = LoanKind.MARKET.name().equals(e.getKind())
                ? forecasts.findById(e.getId()).map(MarketForecastPersistenceAdapter::toDomain).orElse(null) : null;
        return withKind(e, forecast);
    }

    private static Loan withKind(LoanJpaEntity e, MarketForecast forecast) {
        return Loan.restore(toDomain(e), LoanKind.valueOf(e.getKind()), forecast);
    }

    private static void apply(LoanJpaEntity entity, Loan loan) {
        entity.applyAmounts(loan.charges(), loan.total());
        entity.apply(loan.status().name(), loan.weeklyPayment(), loan.remaining(), loan.weeksLeft(),
                loan.consecutiveMisses(), loan.disbursementResends(), loan.disbursedAt().orElse(null),
                loan.scheduledDueAt().orElse(null), loan.nextAttemptAt().orElse(null), loan.closedAt().orElse(null),
                loan.defaultedAt().orElse(null), loan.pendingRequestId().map(RequestId::value).orElse(null),
                loan.pendingKind().map(Enum::name).orElse(null), loan.pendingSince().orElse(null));
        for (Installment i : loan.installments()) {
            InstallmentJpaEntity row = entity.getInstallments().stream()
                    .filter(r -> r.getInstallmentNo() == i.number()).findFirst()
                    .orElseGet(() -> {
                        InstallmentJpaEntity created = InstallmentJpaEntity.newRow(entity, i.number(),
                                i.requestId().value(), i.amount(), i.dueAt(), i.requestedAt());
                        entity.getInstallments().add(created);
                        return created;
                    });
            row.apply(i.penalty(), i.status().name(), i.resolvedAt().orElse(null),
                    i.refundRequestId().map(RequestId::value).orElse(null));
        }
        for (Repayment r : loan.repayments()) {
            RepaymentJpaEntity row = entity.getRepayments().stream()
                    .filter(x -> x.getRepaymentNo() == r.number()).findFirst()
                    .orElseGet(() -> {
                        RepaymentJpaEntity created = RepaymentJpaEntity.newRow(entity, r.number(),
                                r.requestId().value(), r.amount(), r.full(), r.requestedAt());
                        entity.getRepayments().add(created);
                        return created;
                    });
            row.apply(r.status().name(), r.cancelReason().orElse(null), r.resolvedAt().orElse(null),
                    r.refundRequestId().map(RequestId::value).orElse(null));
        }
    }

    private static Loan toDomain(LoanJpaEntity e) {
        List<Installment> installments = e.getInstallments().stream().map(i -> Installment.restore(
                i.getInstallmentNo(), new RequestId(i.getRequestId()), i.getAmount(), i.getDueAt(), i.getRequestedAt(),
                i.getPenalty(), InstallmentStatus.valueOf(i.getStatus()), i.getResolvedAt(),
                i.getRefundRequestId() == null ? null : new RequestId(i.getRefundRequestId()))).toList();
        List<Repayment> repayments = e.getRepayments().stream().map(r -> Repayment.restore(
                r.getRepaymentNo(), new RequestId(r.getRequestId()), r.getAmount(), r.isFullRepayment(),
                r.getRequestedAt(), RepaymentStatus.valueOf(r.getStatus()), r.getCancelReason(), r.getResolvedAt(),
                r.getRefundRequestId() == null ? null : new RequestId(r.getRefundRequestId()))).toList();
        return Loan.restore(new LoanId(e.getId()), new PlayerId(e.getPlayerId()), new BankId(e.getBankId()),
                e.getPrincipal(), e.getAnnualRateBp(), e.getCharges(), e.getTotal(), e.getTermWeeks(),
                new RequestId(e.getDisburseRequestId()), e.getRequestedAt(), LoanStatus.valueOf(e.getStatus()),
                e.getWeeklyPayment(), e.getRemaining(), e.getWeeksLeft(), e.getConsecutiveMisses(),
                e.getDisbursementResends(), e.getDisbursedAt(), e.getScheduledDueAt(), e.getNextAttemptAt(),
                e.getClosedAt(), e.getDefaultedAt(),
                e.getPendingRequestId() == null ? null : new RequestId(e.getPendingRequestId()),
                e.getPendingKind() == null ? null : PaymentKind.valueOf(e.getPendingKind()), e.getPendingSince(),
                installments, repayments);
    }
}
