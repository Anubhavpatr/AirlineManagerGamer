package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.domain.exception.AmountOverLimitException;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.exception.DefaultedException;
import com.airlinemanager.banking.domain.exception.ForecastPendingException;
import com.airlinemanager.banking.domain.exception.InvalidForecastException;
import com.airlinemanager.banking.domain.exception.MarketCapacityExceededException;
import com.airlinemanager.banking.domain.exception.NoResultsYetException;
import com.airlinemanager.banking.domain.exception.InvalidAmountException;
import com.airlinemanager.banking.domain.exception.InvalidTermException;
import com.airlinemanager.banking.domain.exception.LoanNotActiveException;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.exception.PaymentPendingException;
import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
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
            Map.entry(InvalidTermException.class, HttpStatus.BAD_REQUEST),
            Map.entry(InvalidAmountException.class, HttpStatus.BAD_REQUEST),
            Map.entry(InvariantViolationException.class, HttpStatus.BAD_REQUEST),
            Map.entry(BankNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(LoanNotFoundException.class, HttpStatus.NOT_FOUND),
            Map.entry(BankLockedException.class, HttpStatus.CONFLICT),
            Map.entry(AmountOverLimitException.class, HttpStatus.CONFLICT),
            Map.entry(DefaultedException.class, HttpStatus.CONFLICT),
            Map.entry(PaymentPendingException.class, HttpStatus.CONFLICT),
            Map.entry(LoanNotActiveException.class, HttpStatus.CONFLICT),
            // Round 12 part 2 (brief M-d)
            Map.entry(InvalidForecastException.class, HttpStatus.BAD_REQUEST),
            Map.entry(ForecastPendingException.class, HttpStatus.CONFLICT),
            Map.entry(MarketCapacityExceededException.class, HttpStatus.CONFLICT),
            Map.entry(NoResultsYetException.class, HttpStatus.CONFLICT));

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        ProblemDetail problem = problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(),
                e.getMessage());
        if (e instanceof MarketCapacityExceededException over) {
            problem.setProperty("capacity", over.capacity());
            problem.setProperty("outstanding", over.outstanding());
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
