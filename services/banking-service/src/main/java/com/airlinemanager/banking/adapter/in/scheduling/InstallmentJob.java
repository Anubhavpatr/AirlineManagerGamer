package com.airlinemanager.banking.adapter.in.scheduling;

import com.airlinemanager.banking.application.port.in.ChargeInstallmentsUseCase;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Charges every due weekly installment, every {@code app.banking.installment-interval} (ADR 0027, ADR 0019).
 *
 * <p>Takes the lease {@value #LEASE} (2 × interval, at most 5 min), then claims due loans in batches of at
 * most {@value #BATCH} ({@code FOR UPDATE SKIP LOCKED}, keyset by loan id) and runs one mini transaction per
 * claimed loan; the lease is released in {@code finally}. Correctness does not depend on the lease: each
 * loan is re-locked with {@code SKIP LOCKED} and the domain re-checks it (a loan with a request in flight is
 * never charged again); the deterministic request id {@code loan:<loanId>:installment:<k>} and the unique
 * {@code (loan_id, installment_no)} key are the backstops. A failure is logged and the next run retries.
 */
@Component
public class InstallmentJob implements Runnable {

    public static final String LEASE = "banking.installments";
    static final int BATCH = ChargeInstallmentsUseCase.MAX_BATCH;
    /** At most this many claims per run (1000 loans); the next run continues. */
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(InstallmentJob.class);

    private final ChargeInstallmentsUseCase charge;
    private final JobLeases leases;
    private final Duration interval;

    InstallmentJob(ChargeInstallmentsUseCase charge, JobLeases leases,
                   @Value("${app.banking.installment-interval:PT30S}") Duration interval) {
        this.charge = charge;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Installments: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            chargeAll();
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private void chargeAll() {
        try {
            if (!charge.clockStarted()) {
                log.debug("Installments: the game clock has not started");
                return;
            }
        } catch (RuntimeException e) {
            log.error("Installments: could not read the game clock; next run retries", e);
            return;
        }
        LoanId after = null;
        int charged = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<LoanId> claimed;
            try {
                claimed = charge.claimDue(after, BATCH);
            } catch (RuntimeException e) {
                log.error("Installments: could not claim loans; next run retries", e);
                break;
            }
            for (LoanId loan : claimed) {
                try {
                    if (charge.chargeNext(loan) == ChargeInstallmentsUseCase.Outcome.CHARGED) {
                        charged++;
                    }
                } catch (RuntimeException e) {
                    log.error("Installment of loan {} failed; next run retries", loan, e);
                }
                after = loan;
            }
            if (claimed.size() < BATCH) {
                break;
            }
        }
        if (charged > 0) {
            log.info("Installments: {} installments requested", charged);
        }
    }
}
