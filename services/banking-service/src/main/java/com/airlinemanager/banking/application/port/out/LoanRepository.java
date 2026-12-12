package com.airlinemanager.banking.application.port.out;

import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** {@link Loan} aggregates with their installments and repayments. */
public interface LoanRepository {

    /**
     * Advisory xact lock {@code banking.player:<playerId>}: the player's lock, always taken <b>before</b> any
     * of the player's loan rows (lock order: player, then loan). Serialises the limit and default checks of
     * a new loan with every change that could alter them.
     */
    void lockPlayer(PlayerId playerId);

    /** Inserts a new loan (with the PK as backstop). */
    void insert(Loan loan);

    /** Saves an existing loan and its child rows. */
    void save(Loan loan);

    /** Plain read. */
    Optional<Loan> findById(LoanId loanId);

    /** {@code PESSIMISTIC_WRITE} on the loan row; children are read under it. */
    Optional<Loan> findByIdForUpdate(LoanId loanId);

    /** The loan row {@code FOR UPDATE SKIP LOCKED}: empty if absent or held by another transaction. */
    Optional<Loan> findByIdForUpdateSkipLocked(LoanId loanId);

    /** The player's loans, newest first (plain read). */
    List<Loan> findByPlayer(PlayerId playerId);

    /** The loan that sent {@code requestId} (disbursement, installment or repayment), plain read. */
    Optional<LoanId> findLoanIdByRequestId(RequestId requestId);

    /**
     * Installment job claim: {@code ACTIVE} loans with nothing in flight and {@code next_attempt_at <= gameNow},
     * id after {@code after} ({@code null}: from the start), by id, at most {@code limit},
     * {@code FOR UPDATE SKIP LOCKED}.
     */
    List<LoanId> claimDueSkipLocked(LoanId after, Instant gameNow, int limit);

    /**
     * Payment timeout claim: loans with a request in flight since {@code cutoff} or earlier (a disbursement
     * only while it may still be re-sent), oldest first, at most {@code limit}, {@code FOR UPDATE SKIP LOCKED}.
     */
    List<Loan> findPaymentOverdueForUpdateSkipLocked(Instant cutoff, int maxDisbursementResends, int limit);
}
