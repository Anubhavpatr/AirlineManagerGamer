package com.airlinemanager.cargo.adapter.in.scheduling;

import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.joblease.JobLeases;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** The settlement job (ADR 0019): lease first and released always, batches by keyset, one failing player is skipped. */
class CargoSettlementJobTest {

    static final LocalDate DAY = LocalDate.parse("2026-12-14");
    static final SettleCargoDaysUseCase.DayOutcome SETTLED =
            new SettleCargoDaysUseCase.DayOutcome(SettleCargoDaysUseCase.DayOutcome.Kind.SETTLED, DAY, 5, 0, 0);

    final SettleCargoDaysUseCase settle = mock(SettleCargoDaysUseCase.class);
    final JobLeases leases = mock(JobLeases.class);
    final CargoSettlementJob job = new CargoSettlementJob(settle, leases, Duration.ofSeconds(30));

    static List<PlayerId> players(int from, int count) {
        return IntStream.range(from, from + count).mapToObj(i -> new PlayerId(new UUID(0, i + 1))).toList();
    }

    @Test
    void withoutTheLeaseNothingRuns() {
        given(leases.tryAcquire(eq("cargo.settlement"), any())).willReturn(false);
        job.run();
        verifyNoInteractions(settle);
        verify(leases, never()).release(any());
    }

    @Test
    void fullBatchesContinueAfterTheLastPlayerAndAFailureDoesNotStopTheRun() {
        given(leases.tryAcquire(eq("cargo.settlement"), any())).willReturn(true);
        given(settle.lastCompleteGameDay()).willReturn(Optional.of(DAY));
        List<PlayerId> first = players(0, 25);
        given(settle.claimDue(null, DAY, 25)).willReturn(first);
        given(settle.claimDue(first.get(24), DAY, 25)).willReturn(players(25, 3));
        given(settle.settleNext(any(), eq(DAY))).willReturn(SETTLED);
        given(settle.settleNext(first.get(2), DAY)).willThrow(new IllegalStateException("boom"));
        job.run();
        verify(settle, times(28)).settleNext(any(), eq(DAY));
        verify(leases).release("cargo.settlement");
    }

    @Test
    void aRunStopsAfterFortyBatches() {
        given(leases.tryAcquire(any(), any())).willReturn(true);
        given(settle.lastCompleteGameDay()).willReturn(Optional.of(DAY));
        given(settle.claimDue(any(), eq(DAY), anyInt())).willReturn(players(0, 25));
        given(settle.settleNext(any(), any())).willReturn(SETTLED);
        job.run();
        verify(settle, times(40)).claimDue(any(), eq(DAY), eq(25));
    }

    @Test
    void beforeTheClockStartsNothingIsClaimed() {
        given(leases.tryAcquire(any(), any())).willReturn(true);
        given(settle.lastCompleteGameDay()).willReturn(Optional.empty());
        job.run();
        verify(settle, never()).claimDue(any(), any(), anyInt());
        verify(leases).release("cargo.settlement");
        assertThat(job.interval()).isEqualTo(Duration.ofSeconds(30));
    }
}
