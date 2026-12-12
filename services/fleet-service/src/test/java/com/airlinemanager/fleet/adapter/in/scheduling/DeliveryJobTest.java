package com.airlinemanager.fleet.adapter.in.scheduling;

import com.airlinemanager.fleet.application.port.in.DeliverAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.DeliveryBatch;
import com.airlinemanager.joblease.JobLeases;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The {@code fleet.delivery} job (ADR 0020): lease, batches of 25, release in finally. */
class DeliveryJobTest {

    final JobLeases leases = mock(JobLeases.class);
    final DeliverAircraftUseCase deliver = mock(DeliverAircraftUseCase.class);
    final DeliveryJob job = new DeliveryJob(deliver, leases, Duration.ofSeconds(15));

    @Test
    void withoutTheLeaseNothingIsDelivered() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(false);

        job.run();

        verifyNoInteractions(deliver);
        verify(leases, never()).release(anyString());
    }

    @Test
    void takesItsLeaseForTwiceTheIntervalBatchesUntilAShortBatchThenReleases() {
        org.assertj.core.api.Assertions.assertThat(DeliveryJob.LEASE).isEqualTo("fleet.delivery");
        when(leases.tryAcquire(DeliveryJob.LEASE, Duration.ofSeconds(30))).thenReturn(true);
        when(deliver.deliverDueBatch(25)).thenReturn(new DeliveryBatch(25, 25), new DeliveryBatch(3, 2));

        job.run();

        InOrder order = inOrder(leases, deliver);
        order.verify(leases).tryAcquire(DeliveryJob.LEASE, Duration.ofSeconds(30));
        order.verify(deliver, times(2)).deliverDueBatch(25);
        order.verify(leases).release(DeliveryJob.LEASE);
    }

    @Test
    void stopsAtTheRunLimitAndReleasesAfterAFailure() {
        when(leases.tryAcquire(anyString(), any())).thenReturn(true);
        when(deliver.deliverDueBatch(anyInt())).thenReturn(new DeliveryBatch(25, 0));
        job.run();
        verify(deliver, times(DeliveryJob.MAX_BATCHES)).deliverDueBatch(25);

        when(deliver.deliverDueBatch(anyInt())).thenThrow(new IllegalStateException("db down"));
        job.run();
        verify(leases, times(2)).release(DeliveryJob.LEASE);
    }

    @Test
    void theDefaultIntervalIsFifteenSeconds() throws Exception {
        var value = DeliveryJob.class.getDeclaredConstructor(DeliverAircraftUseCase.class, JobLeases.class,
                Duration.class).getParameters()[2].getAnnotation(org.springframework.beans.factory.annotation.Value.class);
        org.assertj.core.api.Assertions.assertThat(value.value()).isEqualTo("${app.fleet.delivery-check-interval:PT15S}");
    }
}
