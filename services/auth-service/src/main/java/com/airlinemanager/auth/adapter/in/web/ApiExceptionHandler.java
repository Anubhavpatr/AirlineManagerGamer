package com.airlinemanager.auth.adapter.in.web;

import com.airlinemanager.auth.domain.exception.EmailAlreadyRegisteredException;
import com.airlinemanager.auth.domain.exception.InvalidCredentialsException;
import com.airlinemanager.auth.domain.exception.UsernameAlreadyTakenException;
import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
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

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS = Map.of(
            UsernameAlreadyTakenException.class, HttpStatus.CONFLICT,
            EmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
            InvalidCredentialsException.class, HttpStatus.UNAUTHORIZED,
            InvariantViolationException.class, HttpStatus.BAD_REQUEST);

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        HttpStatus status = STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY);
        return problem(status, e.code(), e.getMessage());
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
