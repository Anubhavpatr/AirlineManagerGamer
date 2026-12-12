package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.operations.application.port.in.WalletAnswerCommand;
import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.SettlementCursors;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.MarketEstimator;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.PaymentOutcome;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Applies a wallet answer to the daily result or the study that asked, found by request id under
 * {@code PESSIMISTIC_WRITE}; only one of them can match.
 *
 * <p>Lock order: the {@code daily_result} row, then (a refused debit only) the player's
 * {@code settlement_cursor} row, so the loss is carried into the next settled day; or the
 * {@code market_study} row alone. Markets and segments a simulation needs are plain reads.
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final DailyResultRepository results;
    private final SettlementCursors cursors;
    private final MarketStudyRepository studies;
    private final FlownAircraftReplica replica;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final MarketEstimator estimator;
    private final GameClockRepository clocks;
    private final Clock clock;

    public HandleWalletAnswerService(DailyResultRepository results, SettlementCursors cursors,
                                     MarketStudyRepository studies, FlownAircraftReplica replica,
                                     ProcessedEvents processedEvents, DomainEventPublisher eventPublisher,
                                     MarketEstimator estimator, GameClockRepository clocks, Clock clock) {
        this.results = results;
        this.cursors = cursors;
        this.studies = studies;
        this.replica = replica;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.estimator = estimator;
        this.clocks = clocks;
        this.clock = clock;
    }

    /** Inbox entry, aggregate change, cursor change and outbox rows commit together, or none does. */
    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Optional<DailyResult> day = results.findByRequestIdForUpdate(command.requestId())
                .filter(r -> r.playerId().equals(command.playerId()));
        if (day.isPresent()) {
            return onDay(day.get(), command);
        }
        if (command.kind() != WalletAnswerCommand.Kind.CREDITED) {
            Optional<MarketStudy> study = studies.findByDebitRequestIdForUpdate(command.requestId())
                    .filter(s -> s.isOwnedBy(command.playerId()));
            if (study.isPresent()) {
                return onStudy(study.get(), command);
            }
        }
        return Outcome.UNKNOWN_REQUEST; // another asker's request, or the credit of a study refund
    }

    private Outcome onDay(DailyResult result, WalletAnswerCommand command) {
        Instant now = clock.instant();
        PaymentOutcome outcome = switch (command.kind()) {
            case CREDITED -> result.confirmCredit(command.requestId(), now);
            case DEBITED -> result.confirmDebit(command.requestId(), now);
            case DEBIT_REJECTED -> result.rejectDebit(command.requestId(), command.rejectionCode(), now);
        };
        if (outcome == PaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        results.save(result);
        if (outcome == PaymentOutcome.REJECTED) {
            SettlementCursor cursor = cursors.findForUpdate(result.playerId())
                    .orElseThrow(() -> new IllegalStateException("No settlement cursor for " + result.playerId()));
            cursors.save(cursor.withUnpaidLoss(result.unpaidAmount()));
        }
        eventPublisher.publish(result.pullDomainEvents());
        return outcome == PaymentOutcome.REJECTED ? Outcome.DAY_UNPAID : Outcome.DAY_SETTLED;
    }

    private Outcome onStudy(MarketStudy study, WalletAnswerCommand command) {
        Instant now = clock.instant();
        PaymentOutcome outcome = switch (command.kind()) {
            case DEBITED -> study.confirmPayment(command.requestId(), estimator, supplyFor(study),
                    GameCalendar.dayOf(clocks.current().gameTimeAt(now)), now);
            case DEBIT_REJECTED -> study.rejectPayment(command.requestId(), command.rejectionCode(), now);
            case CREDITED -> PaymentOutcome.NO_CHANGE;
        };
        if (outcome == PaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        studies.save(study);
        eventPublisher.publish(study.pullDomainEvents());
        return switch (outcome) {
            case SETTLED -> Outcome.STUDY_COMPLETED;
            case REJECTED -> Outcome.STUDY_CANCELLED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }

    /** The route's current supply, needed only while a simulation waits for its fee. */
    private List<FlownSegment> supplyFor(MarketStudy study) {
        if (!study.awaitsPayment()) {
            return List.of();
        }
        return study.routeId().map(replica::findOpenByRoute).orElse(List.of());
    }
}
