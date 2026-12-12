package com.airlinemanager.network.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.OverdueBatch;
import com.airlinemanager.network.application.port.in.OverduePayment.Kind;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Duration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentTimeoutJobTest {

    final CancelOverduePaymentUseCase useCase = mock(CancelOverduePaymentUseCase.class);
    final JobLeases leases = mock(JobLeases.class);
    final PaymentTimeoutJob job = new PaymentTimeoutJob(useCase, leases, Duration.ofSeconds(30));

    @Test
    void withoutTheLeaseTheJobDoesNothing() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(false);

        job.run();

        verify(useCase, never()).cancelOverdueBatch(any(), anyInt());
        verify(leases, never()).release(anyString());
    }

    @Test
    void takesTheLeaseForTwiceTheIntervalThenBatchesUntilABatchComesBackShortThenReleases() {
        when(leases.tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofMinutes(1))).thenReturn(true);
        when(useCase.cancelOverdueBatch(Kind.ROUTE, 25)).thenReturn(new OverdueBatch(25, 25), new OverdueBatch(3, 2));
        when(useCase.cancelOverdueBatch(Kind.HUB, 25)).thenReturn(new OverdueBatch(0, 0));
        when(useCase.cancelOverdueBatch(Kind.AUDIT, 25)).thenReturn(new OverdueBatch(1, 1));

        job.run();

        InOrder order = inOrder(leases, useCase);
        order.verify(leases).tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofMinutes(1));
        order.verify(useCase, times(2)).cancelOverdueBatch(Kind.ROUTE, 25);
        order.verify(useCase).cancelOverdueBatch(Kind.HUB, 25);
        order.verify(useCase).cancelOverdueBatch(Kind.AUDIT, 25);
        order.verify(leases).release(PaymentTimeoutJob.LEASE);
    }

    @Test
    void aFullBatchEveryTimeStopsAtTheRunLimit() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(useCase.cancelOverdueBatch(any(), anyInt())).thenReturn(new OverdueBatch(25, 0));

        job.run();

        verify(useCase, times(PaymentTimeoutJob.MAX_BATCHES_PER_KIND)).cancelOverdueBatch(Kind.ROUTE, 25);
        verify(leases).release(PaymentTimeoutJob.LEASE);
    }

    @Test
    void aFailingBatchIsLoggedAndTheLeaseIsStillReleased() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(useCase.cancelOverdueBatch(any(), anyInt())).thenThrow(new IllegalStateException("db down"));

        job.run();

        verify(useCase).cancelOverdueBatch(Kind.AUDIT, 25);
        verify(leases).release(PaymentTimeoutJob.LEASE);
    }
}
