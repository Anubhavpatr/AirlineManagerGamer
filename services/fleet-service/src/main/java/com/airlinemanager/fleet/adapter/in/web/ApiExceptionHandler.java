package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.AircraftWornOutException;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.exception.CheckNotNeededException;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OrderNotFoundException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.RunwayTooShortException;
import com.airlinemanager.fleet.domain.exception.SaleValueChangedException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** Maps domain errors to RFC 9457 ProblemDetail with the stable error code in {@code code}. */
@RestControllerAdvice
class ApiExceptionHandler {

    static final String BUSY = "system.busy";
    static final String RETRY_AFTER_SECONDS = "1";

    static final String INVALID_REQUEST = "request.invalid";

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS = Map.ofEntries(
            Map.entry(InvariantViolationException.class, HttpStatus.BAD_REQUEST),
            Map.entry(InvalidCabinException.class, HttpStatus.BAD_REQUEST),
            Map.entry(InvalidQuantityException.class, HttpStatus.BAD_REQUEST),
            Map.entry(OrderNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(InvalidScheduleException.class, HttpStatus.BAD_REQUEST),
            Map.entry(ScheduleOverlapException.class, HttpStatus.CONFLICT),
            Map.entry(ModelNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(ModelLockedException.class, HttpStatus.CONFLICT),
            Map.entry(AircraftNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(OutOfRangeException.class, HttpStatus.CONFLICT),
            Map.entry(RunwayTooShortException.class, HttpStatus.CONFLICT),
            Map.entry(WeeklyHoursExceededException.class, HttpStatus.CONFLICT),
            Map.entry(RouteNotActiveException.class, HttpStatus.CONFLICT),
            Map.entry(AircraftNotInServiceException.class, HttpStatus.CONFLICT),
            Map.entry(AircraftWornOutException.class, HttpStatus.CONFLICT),
            Map.entry(PaymentPendingException.class, HttpStatus.CONFLICT),
            Map.entry(CheckNotNeededException.class, HttpStatus.CONFLICT),
            Map.entry(AircraftAssignedException.class, HttpStatus.CONFLICT),
            Map.entry(SaleValueChangedException.class, HttpStatus.CONFLICT),
            Map.entry(AirportsUnavailableException.class, HttpStatus.SERVICE_UNAVAILABLE));

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        ProblemDetail problem = problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(),
                e.getMessage());
        if (e instanceof ModelLockedException locked) {
            problem.setProperty("unlockResearchId", locked.unlockResearchId());
        }
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleInvalidBody(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .sorted()
                .reduce((a, b) -> a + "; " + b)
                .orElse("Invalid request");
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadable(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Malformed request body");
    }

    /**
     * The database was busy: a lock wait hit {@code lock_timeout} (SQLSTATE 55P03), a deadlock was
     * broken (40P01) or a statement hit {@code statement_timeout} (57014). The request itself is fine
     * and the same request succeeds later, so 503 with {@code Retry-After} (ADR 0019).
     */
    @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class})
    ResponseEntity<ProblemDetail> handleBusy(DataAccessException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
                .body(problem(HttpStatus.SERVICE_UNAVAILABLE, BUSY, "The data is busy right now; try again shortly"));
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
