package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.staff.application.port.in.WalletAnswerCommand;
import com.airlinemanager.staff.application.port.out.PayrollRepository;
import com.airlinemanager.staff.application.port.out.ProcessedEvents;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.PayrollDay;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Applies a wallet answer to the hiring, the training (round 12) or the payroll day that asked (one aggregate per
 * answer). Lock order: the inbox row, then either the workforce row ({@code PESSIMISTIC_WRITE}; a hiring or a
 * training, whose rows are read under it) or the payroll cursor row ({@code PESSIMISTIC_WRITE}; a payroll day). The owner is found by request id with a plain read first; a request
 * id never moves. Answers to other askers' requests and to this service's refunds are ignored.
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final WorkforceRepository workforces;
    private final PayrollRepository payroll;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final PlayerTerms terms;
    private final Clock clock;

    public HandleWalletAnswerService(WorkforceRepository workforces, PayrollRepository payroll,
                                     ProcessedEvents processedEvents, DomainEventPublisher eventPublisher,
                                     PlayerTerms terms,
                                     Clock clock) {
        this.workforces = workforces;
        this.payroll = payroll;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.terms = terms;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.of(Outcome.Kind.DUPLICATE_EVENT);
        }
        Instant now = clock.instant();
        if (workforces.findPlayerByHiringRequestId(command.requestId()).filter(command.playerId()::equals).isPresent()
                || workforces.findPlayerByTrainingRequestId(command.requestId()).filter(command.playerId()::equals)
                .isPresent()) {
            Optional<Workforce> found = workforces.findByIdForUpdate(command.playerId())
                    .filter(w -> w.ownsRequest(command.requestId()));
            if (found.isEmpty()) {
                return Outcome.of(Outcome.Kind.UNKNOWN_REQUEST);
            }
            Workforce workforce = found.get();
            AnswerOutcome outcome = workforce.applyAnswer(command.kind(), command.requestId(),
                    terms.of(command.playerId()).wages(), now);
            if (outcome != AnswerOutcome.NO_CHANGE) {
                workforces.save(workforce);
                eventPublisher.publish(workforce.pullDomainEvents());
            }
            return Outcome.applied(outcome);
        }
        if (payroll.findPlayerByDayRequestId(command.requestId()).filter(command.playerId()::equals).isPresent()) {
            Optional<PayrollCursor> cursor = payroll.findForUpdate(command.playerId());
            Optional<PayrollDay> day = payroll.findDayByRequestId(command.requestId()); // read under the lock
            if (cursor.isEmpty() || day.isEmpty()) {
                return Outcome.of(Outcome.Kind.UNKNOWN_REQUEST);
            }
            AnswerOutcome outcome = cursor.get().applyAnswer(day.get(), command.kind(), now);
            if (outcome != AnswerOutcome.NO_CHANGE) {
                payroll.saveDay(day.get());
                payroll.save(cursor.get());
                eventPublisher.publish(cursor.get().pullDomainEvents());
            }
            return Outcome.applied(outcome);
        }
        return Outcome.of(Outcome.Kind.UNKNOWN_REQUEST); // another asker's request, or a refund's credit
    }
}
