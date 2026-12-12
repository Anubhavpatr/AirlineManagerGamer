package com.airlinemanager.homeview.adapter.in.web;

import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR 0019: lock and statement timeouts become a clean 503 with Retry-After. */
class ApiExceptionHandlerBusyTest {

    final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void aLockTimeoutIs503WithRetryAfter() {
        assertBusy(handler.handleBusy(new CannotAcquireLockException("could not obtain lock (55P03)")));
    }

    @Test
    void aDeadlockAndAStatementTimeoutAreToo() {
        assertBusy(handler.handleBusy(new DeadlockLoserDataAccessException("deadlock (40P01)", null)));
        assertBusy(handler.handleBusy(new QueryTimeoutException("statement timeout (57014)")));
    }

    private static void assertBusy(ResponseEntity<ProblemDetail> response) {
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
        assertThat(response.getBody().getProperties()).containsEntry("code", "system.busy");
    }
}
