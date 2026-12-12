package com.airlinemanager.research.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.research.application.port.in.WalletAnswerCommand;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ProcessedEvents;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.model.DurationScale;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.PaymentOutcome;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Applies a wallet answer to the research purchase or the Lab conversion that asked; only one can match.
 *
 * <p>Locks: research: a plain lookup of the player by the payment's request id, then the
 * {@code player_research} row {@code PESSIMISTIC_WRITE} (the payment is found again inside the locked
 * aggregate); Lab: the {@code lab_conversion} row {@code PESSIMISTIC_WRITE}. Never both. Credits to a
 * research (budget, refunds) are not tracked and count as unknown requests.
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final PlayerResearchRepository researches;
    private final LabConversionRepository conversions;
    private final ResearchCatalogue catalogue;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final DurationScale scale;
    private final Clock clock;

    public HandleWalletAnswerService(PlayerResearchRepository researches, LabConversionRepository conversions,
                                     ResearchCatalogue catalogue, ProcessedEvents processedEvents,
                                     DomainEventPublisher eventPublisher, DurationScale scale, Clock clock) {
        this.researches = researches;
        this.conversions = conversions;
        this.catalogue = catalogue;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.scale = scale;
        this.clock = clock;
    }

    /** Inbox entry, aggregate change and outbox rows commit together, or none does. */
    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        if (command.kind() != WalletAnswerCommand.Kind.CREDITED) {
            Optional<PlayerId> owner = researches.findPlayerByPaymentRequest(command.requestId())
                    .filter(p -> p.equals(command.playerId()));
            if (owner.isPresent()) {
                PlayerResearch research = researches.findForUpdate(owner.get())
                        .orElseThrow(() -> new IllegalStateException("No research profile of " + owner.get()));
                return onResearch(research, command);
            }
        }
        Optional<LabConversion> conversion = conversions.findByRequestIdForUpdate(command.requestId())
                .filter(c -> c.isOwnedBy(command.playerId()));
        if (conversion.isPresent()) {
            return onLab(conversion.get(), command);
        }
        return Outcome.UNKNOWN_REQUEST;
    }

    private Outcome onResearch(PlayerResearch research, WalletAnswerCommand command) {
        Instant now = clock.instant();
        PaymentOutcome outcome = command.kind() == WalletAnswerCommand.Kind.DEBITED
                ? research.confirmDebit(command.requestId(), catalogue.tree(), scale, now)
                : research.rejectDebit(command.requestId(), command.rejectionCode(), now);
        if (outcome == PaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        researches.save(research);
        eventPublisher.publish(research.pullDomainEvents());
        return switch (outcome) {
            case APPLIED -> Outcome.RESEARCH_STARTED;
            case REJECTED -> Outcome.RESEARCH_REJECTED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }

    private Outcome onLab(LabConversion conversion, WalletAnswerCommand command) {
        Instant now = clock.instant();
        boolean debitAnswer = conversion.debitRequestId().equals(command.requestId());
        PaymentOutcome outcome;
        if (debitAnswer) {
            outcome = switch (command.kind()) {
                case DEBITED -> conversion.confirmDebit(command.requestId(), now);
                case DEBIT_REJECTED -> conversion.rejectDebit(command.requestId(), command.rejectionCode(), now);
                case CREDITED -> PaymentOutcome.NO_CHANGE; // a credit answer to a debit: ignored
            };
        } else {
            outcome = command.kind() == WalletAnswerCommand.Kind.CREDITED
                    ? conversion.confirmCredit(command.requestId(), now)
                    : PaymentOutcome.NO_CHANGE; // a debit answer to a credit: ignored
        }
        if (outcome == PaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        conversions.save(conversion);
        eventPublisher.publish(conversion.pullDomainEvents());
        return switch (outcome) {
            case APPLIED -> debitAnswer ? Outcome.LAB_CREDIT_REQUESTED : Outcome.LAB_COMPLETED;
            case REJECTED -> Outcome.LAB_CANCELLED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }
}
