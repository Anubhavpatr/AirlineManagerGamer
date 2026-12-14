package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.application.port.in.ExtendLoanUseCase;
import com.airlinemanager.banking.application.port.in.GetBanksQuery;
import com.airlinemanager.banking.application.port.in.GetLoansQuery;
import com.airlinemanager.banking.application.port.in.QuoteLoanQuery;
import com.airlinemanager.banking.application.port.in.RepayLoanUseCase;
import com.airlinemanager.banking.application.port.in.ShortenLoanUseCase;
import com.airlinemanager.banking.application.port.in.TakeLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeLoanUseCase;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.InvariantViolationException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The Banking HTTP API (frozen contract, round 8 brief section B). The player id comes only from the
 * validated JWT ({@code sub}); another player's loan answers 404.
 */
@RestController
@RequestMapping("/api/banking")
class BankingController {

    private final GetBanksQuery getBanks;
    private final QuoteLoanQuery quote;
    private final TakeLoanUseCase takeLoan;
    private final GetLoansQuery getLoans;
    private final RepayLoanUseCase repay;
    private final ShortenLoanUseCase shorten;
    private final ExtendLoanUseCase extend;

    BankingController(GetBanksQuery getBanks, QuoteLoanQuery quote, TakeLoanUseCase takeLoan, GetLoansQuery getLoans,
                      RepayLoanUseCase repay, ShortenLoanUseCase shorten, ExtendLoanUseCase extend) {
        this.getBanks = getBanks;
        this.quote = quote;
        this.takeLoan = takeLoan;
        this.getLoans = getLoans;
        this.repay = repay;
        this.shorten = shorten;
        this.extend = extend;
    }

    @GetMapping("/banks")
    List<BankResponse> banks(@AuthenticationPrincipal Jwt jwt) {
        return getBanks.banks(player(jwt)).stream().map(BankResponse::from).toList();
    }

    /** No side effects. */
    @GetMapping("/quote")
    QuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @RequestParam String bankId, @RequestParam long principal,
                        @RequestParam int termWeeks) {
        player(jwt);
        return QuoteResponse.from(quote.quote(bankId(bankId), principal, termWeeks));
    }

    /** {@code 202}: the loan waits for the wallet to credit the principal. */
    @PostMapping("/loans")
    @ResponseStatus(HttpStatus.ACCEPTED)
    LoanAcceptedResponse take(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TakeLoanRequest request) {
        return LoanAcceptedResponse.from(takeLoan.take(new TakeLoanCommand(player(jwt), bankId(request.bankId()),
                request.principal(), request.termWeeks())));
    }

    /** Newest first, without installments. */
    @GetMapping("/loans")
    List<LoanResponse> loans(@AuthenticationPrincipal Jwt jwt) {
        return getLoans.loans(player(jwt)).stream().map(LoanResponse::summary).toList();
    }

    @GetMapping("/loans/{loanId}")
    LoanResponse loan(@AuthenticationPrincipal Jwt jwt, @PathVariable String loanId) {
        return LoanResponse.detail(getLoans.loan(player(jwt), loanId(loanId)));
    }

    @PostMapping("/loans/{loanId}/repayments")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RepaymentAcceptedResponse repay(@AuthenticationPrincipal Jwt jwt, @PathVariable String loanId,
                                    @Valid @RequestBody RepaymentRequest request) {
        LoanId id = loanId(loanId);
        return accepted(id, repay.repay(player(jwt), id, request.amount()));
    }

    @PostMapping("/loans/{loanId}/repay-all")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RepaymentAcceptedResponse repayAll(@AuthenticationPrincipal Jwt jwt, @PathVariable String loanId) {
        LoanId id = loanId(loanId);
        return accepted(id, repay.repay(player(jwt), id, null));
    }

    @PostMapping("/loans/{loanId}/shorten")
    LoanResponse shorten(@AuthenticationPrincipal Jwt jwt, @PathVariable String loanId,
                         @Valid @RequestBody ShortenRequest request) {
        return LoanResponse.detail(shorten.shorten(player(jwt), loanId(loanId), request.weeks()));
    }

    /** Round 10 (B2): extends the term by whole weeks; extra charges for the extra weeks. */
    @PostMapping("/loans/{loanId}/extend")
    LoanResponse extend(@AuthenticationPrincipal Jwt jwt, @PathVariable String loanId,
                        @Valid @RequestBody ExtendRequest request) {
        return LoanResponse.detail(extend.extend(player(jwt), loanId(loanId), request.weeks()));
    }

    private static RepaymentAcceptedResponse accepted(LoanId loanId, RequestId requestId) {
        return new RepaymentAcceptedResponse(loanId.toString(), requestId.toString());
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name a loan: same answer as an unknown one. */
    private static LoanId loanId(String raw) {
        try {
            return LoanId.of(raw);
        } catch (InvariantViolationException e) {
            throw new LoanNotFoundException("No loan " + raw);
        }
    }

    private static BankId bankId(String raw) {
        return BankId.tryParse(raw).orElseThrow(() -> new BankNotFoundException("No bank " + raw));
    }
}
