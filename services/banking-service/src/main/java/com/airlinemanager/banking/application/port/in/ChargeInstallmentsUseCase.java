package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.LoanId;

import java.util.List;

/** The installment job's work (lease {@code banking.installments}): claim due loans, then one mini transaction per loan. */
public interface ChargeInstallmentsUseCase {

    int MAX_BATCH = 25;

    /** {@code false} until the game clock has started (nothing is due before). */
    boolean clockStarted();

    /** One short claim transaction: due loan ids after {@code after}, {@code FOR UPDATE SKIP LOCKED}, at most {@code limit}. */
    List<LoanId> claimDue(LoanId after, int limit);

    /** One mini transaction: the loan row {@code SKIP LOCKED}, domain re-check, the installment's debit. */
    Outcome chargeNext(LoanId loanId);

    enum Outcome { CHARGED, NOT_DUE, BUSY }
}
