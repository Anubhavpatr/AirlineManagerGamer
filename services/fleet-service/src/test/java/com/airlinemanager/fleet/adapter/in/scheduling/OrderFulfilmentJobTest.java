package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase;
import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase.Step;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.joblease.JobLeases;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The {@code fleet.order-fulfilment} job's loop (ADR 0039): lease, claims, one step per aircraft, the run limit. */
class OrderFulfilmentJobTest {

    final JobLeases leases = mock(JobLeases.class);
    final FulfilOrdersUseCase fulfil = mock(FulfilOrdersUseCase.class);
    final OrderFulfilmentJob job = new OrderFulfilmentJob(fulfil, leases, Duration.ofSeconds(15));

    static AircraftOrderId id(int n) {
        return new AircraftOrderId(new UUID(0L, n));
    }

    @Test
    void withoutTheLeaseNothingHappens() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(false);

        job.run();

        verifyNoInteractions(fulfil);
        verify(leases, never()).release(anyString());
    }

    @Test
    void createsEachAircraftOfAClaimedOrderInItsOwnStepUntilCompletedThenReleases() {
        when(leases.tryAcquire(OrderFulfilmentJob.LEASE, Duration.ofSeconds(30))).thenReturn(true);
        when(fulfil.claimPaid(isNull(), eq(25))).thenReturn(List.of(id(1), id(2)));
        when(fulfil.fulfilNext(id(1))).thenReturn(Step.CREATED, Step.CREATED, Step.COMPLETED);
        when(fulfil.fulfilNext(id(2))).thenReturn(Step.HELD_ELSEWHERE);

        job.run();

        InOrder order = inOrder(leases, fulfil);
        order.verify(leases).tryAcquire(OrderFulfilmentJob.LEASE, Duration.ofSeconds(30));
        order.verify(fulfil).claimPaid(null, 25);
        order.verify(fulfil, times(3)).fulfilNext(id(1));
        order.verify(fulfil).fulfilNext(id(2));
        order.verify(leases).release(OrderFulfilmentJob.LEASE);
    }

    @Test
    void atMostFortyAircraftPerRun() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        List<AircraftOrderId> first = new ArrayList<>(IntStream.rangeClosed(1, 25).mapToObj(OrderFulfilmentJobTest::id).toList());
        List<AircraftOrderId> second = IntStream.rangeClosed(26, 50).mapToObj(OrderFulfilmentJobTest::id).toList();
        when(fulfil.claimPaid(isNull(), eq(25))).thenReturn(first);
        when(fulfil.claimPaid(eq(id(25)), eq(25))).thenReturn(second);
        // every order has two aircraft left
        when(fulfil.fulfilNext(any())).thenReturn(Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED, Step.CREATED, Step.COMPLETED,
                Step.CREATED, Step.COMPLETED);

        job.run();

        verify(fulfil, times(OrderFulfilmentJob.MAX_AIRCRAFT)).fulfilNext(any());
        verify(fulfil, never()).claimPaid(eq(id(25)), anyInt()); // 25 orders × 2 > 40: the first claim suffices
        verify(leases).release(OrderFulfilmentJob.LEASE);
    }

    @Test
    void aFullClaimIsFollowedByTheNextPageKeysetByOrderId() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        List<AircraftOrderId> first = IntStream.rangeClosed(1, 25).mapToObj(OrderFulfilmentJobTest::id).toList();
        when(fulfil.claimPaid(isNull(), eq(25))).thenReturn(first);
        when(fulfil.claimPaid(eq(id(25)), eq(25))).thenReturn(List.of());
        when(fulfil.fulfilNext(any())).thenReturn(Step.NOTHING_TO_DO);

        job.run();

        verify(fulfil).claimPaid(id(25), 25);
    }

    @Test
    void aFailedStepMovesOnToTheNextOrderAndAFailedClaimEndsTheRun() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(fulfil.claimPaid(isNull(), eq(25))).thenReturn(List.of(id(1), id(2)));
        when(fulfil.fulfilNext(id(1))).thenThrow(new IllegalStateException("lock timeout"));
        when(fulfil.fulfilNext(id(2))).thenReturn(Step.COMPLETED);

        job.run();

        verify(fulfil).fulfilNext(id(2));

        when(fulfil.claimPaid(any(), anyInt())).thenThrow(new IllegalStateException("db down"));
        job.run();
        verify(leases, times(2)).release(OrderFulfilmentJob.LEASE);
    }

    @Test
    void aFailedReleaseIsSwallowed() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(fulfil.claimPaid(any(), anyInt())).thenReturn(List.of());
        doThrow(new IllegalStateException("db down")).when(leases).release(anyString());

        job.run(); // no exception
    }
}
