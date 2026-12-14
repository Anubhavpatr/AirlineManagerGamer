package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.exception.InvalidAreaException;
import com.airlinemanager.staff.domain.exception.InvalidTrainingStepException;
import com.airlinemanager.staff.domain.exception.NotEnoughTrainableWorkersException;
import com.airlinemanager.staff.domain.exception.TrainingNotFoundException;
import com.airlinemanager.staff.domain.exception.TrainingPendingException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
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
            Map.entry(InvalidWorkersException.class, HttpStatus.BAD_REQUEST),
            Map.entry(InvariantViolationException.class, HttpStatus.BAD_REQUEST),
            Map.entry(HiringNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(NotEnoughAgencyWorkersException.class, HttpStatus.CONFLICT),
            Map.entry(NotEnoughIdleWorkersException.class, HttpStatus.CONFLICT),
            Map.entry(HiringPendingException.class, HttpStatus.CONFLICT),
            // round 12 (brief T-g): training
            Map.entry(InvalidAreaException.class, HttpStatus.BAD_REQUEST),
            Map.entry(InvalidTrainingStepException.class, HttpStatus.BAD_REQUEST),
            Map.entry(TrainingNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(NotEnoughTrainableWorkersException.class, HttpStatus.CONFLICT),
            Map.entry(TrainingPendingException.class, HttpStatus.CONFLICT));

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        return problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(), e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadable(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Malformed request body");
    }

    /**
     * The database was busy (lock timeout 55P03, deadlock 40P01, statement timeout 57014): the same request
     * succeeds later, so 503 with {@code Retry-After} (ADR 0019).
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
