package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.ExpireOverduePaymentUseCase;
import com.airlinemanager.fleet.application.port.in.ListAssignedAircraftQuery;
import com.airlinemanager.fleet.application.port.in.OverdueBatch;
import com.airlinemanager.fleet.application.port.in.UnassignWornOutAircraftUseCase;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.joblease.JobLeases;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JobsTest {

    final JobLeases leases = mock(JobLeases.class);
    final ExpireOverduePaymentUseCase expire = mock(ExpireOverduePaymentUseCase.class);
    final ListAssignedAircraftQuery assigned = mock(ListAssignedAircraftQuery.class);
    final UnassignWornOutAircraftUseCase unassign = mock(UnassignWornOutAircraftUseCase.class);
    final PaymentTimeoutJob timeoutJob = new PaymentTimeoutJob(expire, leases, Duration.ofSeconds(30));
    final WornOutAircraftJob wornOutJob = new WornOutAircraftJob(assigned, unassign, leases, Duration.ofMinutes(1));

    @BeforeEach
    void noOverdueOrdersByDefault() {
        when(expire.expireOverdueOrderBatch(anyInt())).thenReturn(new OverdueBatch(0, 0));
    }

    @Test
    void theTimeoutJobThenTimesOutOverdueOrdersAsASecondClaim() {
        when(leases.tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofMinutes(1))).thenReturn(true);
        when(expire.expireOverdueBatch(25)).thenReturn(new OverdueBatch(2, 2));
        when(expire.expireOverdueOrderBatch(25)).thenReturn(new OverdueBatch(25, 25), new OverdueBatch(1, 1));

        timeoutJob.run();

        InOrder order = inOrder(leases, expire);
        order.verify(expire).expireOverdueBatch(25);
        order.verify(expire, times(2)).expireOverdueOrderBatch(25);
        order.verify(leases).release(PaymentTimeoutJob.LEASE);
    }

    @Test
    void theOrderClaimStopsAtTheRunLimitAndRunsEvenWhenTheAircraftClaimFailed() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(expire.expireOverdueBatch(anyInt())).thenThrow(new IllegalStateException("db down"));
        when(expire.expireOverdueOrderBatch(anyInt())).thenReturn(new OverdueBatch(25, 0));

        timeoutJob.run();

        verify(expire, times(PaymentTimeoutJob.MAX_BATCHES)).expireOverdueOrderBatch(25);
        verify(leases).release(PaymentTimeoutJob.LEASE);
    }

    @Test
    void withoutTheLeaseNeitherJobDoesAnything() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(false);

        timeoutJob.run();
        wornOutJob.run();

        verifyNoInteractions(expire, assigned, unassign);
        verify(leases, never()).release(anyString());
    }

    @Test
    void theTimeoutJobBatchesUntilAShortBatchThenReleases() {
        when(leases.tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofMinutes(1))).thenReturn(true);
        when(expire.expireOverdueBatch(25)).thenReturn(new OverdueBatch(25, 25), new OverdueBatch(4, 3));

        timeoutJob.run();

        InOrder order = inOrder(leases, expire);
        order.verify(leases).tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofMinutes(1));
        order.verify(expire, times(2)).expireOverdueBatch(25);
        order.verify(leases).release(PaymentTimeoutJob.LEASE);
    }

    @Test
    void theTimeoutJobStopsAtTheRunLimitAndReleasesAfterAFailure() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(expire.expireOverdueBatch(anyInt())).thenReturn(new OverdueBatch(25, 0));
        timeoutJob.run();
        verify(expire, times(PaymentTimeoutJob.MAX_BATCHES)).expireOverdueBatch(25);

        when(expire.expireOverdueBatch(anyInt())).thenThrow(new IllegalStateException("db down"));
        timeoutJob.run();
        verify(leases, times(2)).release(PaymentTimeoutJob.LEASE);
    }

    @Test
    void theWornOutJobTakesItsLeaseForTwiceTheIntervalChecksEachAircraftAndReleases() {
        AircraftId a = new AircraftId(UUID.randomUUID());
        AircraftId b = new AircraftId(UUID.randomUUID());
        when(leases.tryAcquire(WornOutAircraftJob.LEASE, Duration.ofMinutes(2))).thenReturn(true);
        when(assigned.assignedAircraft(null, WornOutAircraftJob.PAGE)).thenReturn(List.of(a, b));
        when(unassign.unassignIfWornOut(a)).thenThrow(new IllegalStateException("lock timeout"));

        wornOutJob.run();

        verify(unassign).unassignIfWornOut(b);
        verify(leases).release(WornOutAircraftJob.LEASE);
    }

    @Test
    void aFailedReleaseIsSwallowed() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(assigned.assignedAircraft(any(), anyInt())).thenReturn(List.of());
        doThrow(new IllegalStateException("db down")).when(leases).release(anyString());

        wornOutJob.run(); // no exception
    }
}
