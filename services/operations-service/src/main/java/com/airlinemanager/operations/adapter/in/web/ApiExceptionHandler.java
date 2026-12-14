package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.exception.AirportNotFoundException;
import com.airlinemanager.operations.domain.exception.AirportsUnavailableException;
import com.airlinemanager.operations.domain.exception.FareChangeCooldownException;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.exception.InvalidServiceSettingException;
import com.airlinemanager.operations.domain.exception.RouteClosedException;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.exception.SameAirportException;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.exception.ServiceSettingLockedException;
import com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException;
import com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException;
import com.airlinemanager.operations.domain.exception.StudyNotFoundException;
import com.airlinemanager.operations.domain.exception.UnknownServiceException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Map;

/** Maps domain errors to RFC 9457 ProblemDetail with the stable error code in {@code code}. */
@RestControllerAdvice
class ApiExceptionHandler {

    static final String BUSY = "system.busy";
    static final String RETRY_AFTER_SECONDS = "1";
    static final String INVALID_REQUEST = "request.invalid";

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS = Map.ofEntries(
            Map.entry(FareOutOfRangeException.class, HttpStatus.BAD_REQUEST),
            Map.entry(SameAirportException.class, HttpStatus.BAD_REQUEST),
            Map.entry(SpendingOutOfRangeException.class, HttpStatus.BAD_REQUEST),
            Map.entry(SpendingChangeCooldownException.class, HttpStatus.CONFLICT),
            Map.entry(InvariantViolationException.class, HttpStatus.BAD_REQUEST),
            Map.entry(RouteMarketNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(StudyNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(AirportNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(FareChangeCooldownException.class, HttpStatus.CONFLICT),
            Map.entry(RouteClosedException.class, HttpStatus.CONFLICT),
            Map.entry(AirportsUnavailableException.class, HttpStatus.SERVICE_UNAVAILABLE),
            Map.entry(UnknownServiceException.class, HttpStatus.NOT_FOUND),
            Map.entry(InvalidServiceSettingException.class, HttpStatus.BAD_REQUEST),
            Map.entry(ServiceSettingLockedException.class, HttpStatus.CONFLICT),
            Map.entry(ServiceChangeCooldownException.class, HttpStatus.CONFLICT));

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        ProblemDetail problem = problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(),
                e.getMessage());
        if (e instanceof FareChangeCooldownException cooldown) {
            problem.setProperty("changeableAt", cooldown.changeableAt().toString());
        }
        if (e instanceof SpendingChangeCooldownException cooldown) {
            problem.setProperty("changeableAt", cooldown.changeableAt().toString());
        }
        if (e instanceof ServiceChangeCooldownException cooldown) {
            problem.setProperty("changeableAt", cooldown.changeableAt().toString());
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

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ProblemDetail handleMissingParameter(MissingServletRequestParameterException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, e.getParameterName() + " is required");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, e.getName() + " is malformed");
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
