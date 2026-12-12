package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.banking.application.port.in.WalletAnswerCommand;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.ProcessedEvents;
import com.airlinemanager.banking.domain.model.AnswerOutcome;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Applies a wallet answer to the loan that asked.
 *
 * <p>Lock order: the inbox row (unique insert), then the player's advisory xact lock
 * {@code banking.player:<playerId>} (an answer can default a loan, which a new loan's check must see),
 * then the loan row {@code PESSIMISTIC_WRITE}. The loan is found by request id with a plain read first;
 * the request id never moves between loans.
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final LoanRepository loans;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final Clock clock;

    public HandleWalletAnswerService(LoanRepository loans, ProcessedEvents processedEvents,
                                     DomainEventPublisher eventPublisher, GameClockRepository clocks, Clock clock) {
        this.loans = loans;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.clock = clock;
    }

    /** Inbox entry, loan change and outbox rows commit together, or none does. */
    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.of(Outcome.Kind.DUPLICATE_EVENT);
        }
        Optional<LoanId> loanId = loans.findLoanIdByRequestId(command.requestId());
        if (loanId.isEmpty()) {
            return Outcome.of(Outcome.Kind.UNKNOWN_REQUEST); // another asker's request, or a refund's credit
        }
        loans.lockPlayer(command.playerId());
        Optional<Loan> found = loans.findByIdForUpdate(loanId.get())
                .filter(l -> l.isOwnedBy(command.playerId()) && l.ownsRequest(command.requestId()));
        if (found.isEmpty()) {
            return Outcome.of(Outcome.Kind.UNKNOWN_REQUEST);
        }
        Loan loan = found.get();
        Instant now = clock.instant();
        AnswerOutcome outcome = loan.applyAnswer(command.kind(), command.requestId(),
                clocks.current().gameTimeAt(now), now);
        if (outcome != AnswerOutcome.NO_CHANGE) {
            loans.save(loan);
            eventPublisher.publish(loan.pullDomainEvents());
        }
        return Outcome.applied(outcome);
    }
}
