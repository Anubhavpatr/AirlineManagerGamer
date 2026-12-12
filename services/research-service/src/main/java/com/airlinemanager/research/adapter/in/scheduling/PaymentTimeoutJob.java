package com.airlinemanager.research.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.research.application.port.in.CancelOverduePaymentsUseCase;
import com.airlinemanager.research.application.port.in.JobRowOutcome;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.PlayerId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Gives up on research and Lab R$ debits with no wallet answer within {@code app.research.payment-timeout},
 * every {@code app.research.payment-timeout-interval} (ADR 0026, ADR 0019): lease {@value #LEASE}, claims
 * of at most {@value #BATCH} rows ({@code FOR UPDATE SKIP LOCKED}, keyset), one mini transaction per row
 * with a domain re-check, release in {@code finally}.
 */
@Component
public class PaymentTimeoutJob implements Runnable {

    public static final String LEASE = "research.payment-timeout";
    static final int BATCH = CancelOverduePaymentsUseCase.MAX_BATCH;
    static final int MAX_BATCHES = 40;

    private static final Logger log = LoggerFactory.getLogger(PaymentTimeoutJob.class);

    private final CancelOverduePaymentsUseCase timeouts;
    private final JobLeases leases;
    private final Duration interval;

    PaymentTimeoutJob(CancelOverduePaymentsUseCase timeouts, JobLeases leases,
                      @Value("${app.research.payment-timeout-interval:PT15S}") Duration interval) {
        this.timeouts = timeouts;
        this.leases = leases;
        this.interval = interval;
    }

    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        if (!leases.tryAcquire(LEASE, JobSchedules.leaseDuration(interval))) {
            log.debug("Payment timeout: lease {} held by another replica, skipping this run", LEASE);
            return;
        }
        try {
            int research = cancelResearch();
            int lab = cancelConversions();
            if (research + lab > 0) {
                log.info("Payment timeout: {} researches and {} Lab conversions cancelled (research.payment_timeout)",
                        research, lab);
            }
        } finally {
            Leases.releaseQuietly(leases, LEASE, log);
        }
    }

    private int cancelResearch() {
        int cancelled = 0;
        PlayerId after = null;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<PlayerId> claimed;
            try {
                claimed = timeouts.claimOverdueResearch(after, BATCH);
            } catch (RuntimeException e) {
                log.error("Payment timeout: could not claim researches; next run retries", e);
                break;
            }
            for (PlayerId player : claimed) {
                after = player;
                try {
                    if (timeouts.cancelOverdueResearch(player) == JobRowOutcome.APPLIED) {
                        cancelled++;
                    }
                } catch (RuntimeException e) {
                    log.error("Payment timeout of player {} failed; next run retries", player, e);
                }
            }
            if (claimed.size() < BATCH) {
                break;
            }
        }
        return cancelled;
    }

    private int cancelConversions() {
        int cancelled = 0;
        ConversionId after = null;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<ConversionId> claimed;
            try {
                claimed = timeouts.claimOverdueConversions(after, BATCH);
            } catch (RuntimeException e) {
                log.error("Payment timeout: could not claim Lab conversions; next run retries", e);
                break;
            }
            for (ConversionId conversion : claimed) {
                after = conversion;
                try {
                    if (timeouts.cancelOverdueConversion(conversion) == JobRowOutcome.APPLIED) {
                        cancelled++;
                    }
                } catch (RuntimeException e) {
                    log.error("Payment timeout of Lab conversion {} failed; next run retries", conversion, e);
                }
            }
            if (claimed.size() < BATCH) {
                break;
            }
        }
        return cancelled;
    }
}
