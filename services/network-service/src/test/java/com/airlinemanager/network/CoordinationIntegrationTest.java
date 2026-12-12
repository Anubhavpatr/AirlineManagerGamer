package com.airlinemanager.network;

import com.airlinemanager.joblease.JobLeases;
import com.airlinemanager.network.adapter.in.scheduling.PaymentTimeoutJob;
import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.OverduePayment;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Multi-replica coordination on a real PostgreSQL (ADR 0019): the payment timeout claim skips rows
 * another transaction holds, two concurrent job runs cancel each route once, the job lease admits
 * one runner, and the connection carries the configured timeouts. Needs Docker: CI only.
 */
@Tag("integration")
class CoordinationIntegrationTest extends NetworkIntegrationTestSupport {

    @Autowired CancelOverduePaymentUseCase cancelOverduePayment;
    @Autowired JobLeases leases;

    @Test
    void theConnectionHasTheLockAndStatementTimeouts() {
        String settings = tx.execute(s -> String.valueOf(entityManager.createNativeQuery(
                "SELECT current_setting('lock_timeout') || ',' || current_setting('statement_timeout') || ','"
                        + " || current_setting('idle_in_transaction_session_timeout')").getSingleResult()));
        assertThat(settings).isEqualTo("5s,30s,30s");
    }

    @Test
    void theTimeoutClaimSkipsARowThatAnotherTransactionHolds() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.silence(player);
        String held = open(player, "DXB", "JFK").getBody().get("routeId").asText();
        String free = open(player, "DXB", "LHR").getBody().get("routeId").asText();
        WALLET.awaitCommands(player, 2);

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            entityManager.createNativeQuery("SELECT 1 FROM route WHERE route_id = CAST(:id AS uuid) FOR UPDATE")
                    .setParameter("id", held).getResultList();
            locked.countDown();
            try {
                done.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
        try {
            clock.advance(Duration.ofMinutes(11));
            long started = System.nanoTime();
            drain();
            assertThat(Duration.ofNanos(System.nanoTime() - started)).as("never waits on the held row")
                    .isLessThan(Duration.ofSeconds(4));
            assertThat(status(player, free)).isEqualTo("CANCELLED");
            assertThat(status(player, held)).isEqualTo("PENDING_PAYMENT");
        } finally {
            done.countDown();
            holder.get(10, TimeUnit.SECONDS);
        }
        try {
            drain(); // the next run takes it
            assertThat(status(player, held)).isEqualTo("CANCELLED");
        } finally {
            clock.reset();
        }
    }

    @Test
    void twoConcurrentJobRunsCancelEachRouteExactlyOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");
        WALLET.silence(player);
        List<String> routes = List.of(
                open(player, "DXB", "JFK").getBody().get("routeId").asText(),
                open(player, "DXB", "LHR").getBody().get("routeId").asText(),
                open(player, "DXB", "CDG").getBody().get("routeId").asText());
        WALLET.awaitCommands(player, 3);

        clock.advance(Duration.ofMinutes(11));
        try {
            CountDownLatch start = new CountDownLatch(1);
            CompletableFuture<?>[] runs = new CompletableFuture<?>[4];
            for (int i = 0; i < runs.length; i++) {
                runs[i] = CompletableFuture.runAsync(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    // Half go through the leased job, half call the claim directly, as if the
                    // lease of a stalled replica had expired.
                    timeoutJob.run();
                    cancelOverduePayment.cancelOverdueBatch(OverduePayment.Kind.ROUTE, 25);
                });
            }
            start.countDown();
            CompletableFuture.allOf(runs).get(60, TimeUnit.SECONDS);
            drain();
        } finally {
            clock.reset();
        }

        routes.forEach(id -> assertThat(status(player, id)).isEqualTo("CANCELLED"));
        List<JsonNode> events = routeEvents(player, 6);
        assertThat(events).extracting(e -> e.get("eventType").asText())
                .filteredOn("network.RouteOpeningCancelled"::equals).hasSize(3);
    }

    @Test
    void theJobLeaseAdmitsOneHolderAtATime() {
        assertThat(leases.tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofSeconds(30))).isTrue();
        try {
            JobLeases otherReplica = new JobLeases(entityManager,
                    tx.getTransactionManager(), java.time.Clock.systemUTC(), "other-replica");
            assertThat(otherReplica.tryAcquire(PaymentTimeoutJob.LEASE, Duration.ofSeconds(30))).isFalse();
        } finally {
            leases.release(PaymentTimeoutJob.LEASE);
        }
    }

    /** Runs the claim until nothing is left, without the lease (the job's lease may be held elsewhere). */
    private void drain() {
        for (OverduePayment.Kind kind : OverduePayment.Kind.values()) {
            while (cancelOverduePayment.cancelOverdueBatch(kind, 25).claimed() == 25) {
                // next batch
            }
        }
    }

    private String status(String player, String routeId) {
        return get(player, "/api/network/routes/" + routeId).getBody().get("status").asText();
    }
}
