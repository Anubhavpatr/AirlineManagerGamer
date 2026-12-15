package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.domain.model.Installment;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.Repayment;

import java.time.Instant;
import java.util.List;

/**
 * A loan ({@code GET /api/banking/loans}, {@code /{loanId}}, {@code POST …/shorten}). {@code nextDueAt} is
 * a game instant (null unless {@code ACTIVE}); {@code paymentPending} is true while a request waits for
 * the wallet. {@code installments} and {@code repayments} oldest first; the list endpoint leaves them
 * out ({@code null}). Round 12, additive: {@code kind} ({@code EXPRESS | MARKET}) and {@code forecast} ({@code null}
 * for an express loan).
 */
record LoanResponse(String loanId, String bankId, String status, long principal, int annualRateBp, long charges,
                    long total, int termWeeks, long weeklyPayment, long remaining, int weeksLeft,
                    int consecutiveMisses, Instant nextDueAt, boolean paymentPending, Instant requestedAt,
                    Instant disbursedAt, Instant closedAt, Instant defaultedAt, List<InstallmentDto> installments,
                    List<RepaymentDto> repayments, String kind, ForecastDto forecast) {

    /** {@code dueAt}: game instant. */
    record InstallmentDto(int installment, long amount, long penalty, String status, Instant dueAt,
                          Instant requestedAt, Instant resolvedAt) {

        static InstallmentDto from(Installment i) {
            return new InstallmentDto(i.number(), i.amount(), i.penalty(), i.status().name(), i.dueAt(),
                    i.requestedAt(), i.resolvedAt().orElse(null));
        }
    }

    record RepaymentDto(int repayment, String requestId, long amount, boolean full, String status,
                        String cancelReason, Instant requestedAt, Instant resolvedAt) {

        static RepaymentDto from(Repayment r) {
            return new RepaymentDto(r.number(), r.requestId().toString(), r.amount(), r.full(), r.status().name(),
                    r.cancelReason().orElse(null), r.requestedAt(), r.resolvedAt().orElse(null));
        }
    }

    static LoanResponse summary(Loan l) {
        return of(l, null, null);
    }

    static LoanResponse detail(Loan l) {
        return of(l, l.installments().stream().map(InstallmentDto::from).toList(),
                l.repayments().stream().map(RepaymentDto::from).toList());
    }

    private static LoanResponse of(Loan l, List<InstallmentDto> installments, List<RepaymentDto> repayments) {
        Instant nextDue = l.status() == com.airlinemanager.banking.domain.model.LoanStatus.ACTIVE
                ? l.nextAttemptAt().orElse(null) : null;
        return new LoanResponse(l.id().toString(), l.bankId().code(), l.status().name(), l.principal(),
                l.annualRateBp(), l.charges(), l.total(), l.termWeeks(), l.weeklyPayment(), l.remaining(),
                l.weeksLeft(), l.consecutiveMisses(), nextDue, l.pendingKind().isPresent(), l.requestedAt(),
                l.disbursedAt().orElse(null), l.closedAt().orElse(null), l.defaultedAt().orElse(null), installments,
                repayments, l.kind().name(), ForecastDto.from(l.forecast().orElse(null)));
    }
}
