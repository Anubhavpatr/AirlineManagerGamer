package com.airlinemanager.wallet.application.service;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.application.port.out.ProcessedEvents;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import com.airlinemanager.wallet.domain.model.DebitOutcome;
import com.airlinemanager.wallet.domain.model.RequestKind;
import com.airlinemanager.wallet.domain.model.Wallet;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

public class DebitWalletService implements DebitWalletUseCase {

    private final WalletRepository wallets;
    private final WalletRequestLog requestLog;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public DebitWalletService(WalletRepository wallets, WalletRequestLog requestLog, ProcessedEvents processedEvents,
                              DomainEventPublisher eventPublisher, Clock clock) {
        this.wallets = wallets;
        this.requestLog = requestLog;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** Inbox entry, wallet change, request log entry and outbox row commit together, or none does. */
    @Override
    @Transactional
    public Outcome debit(DebitWalletCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        // Lock first: concurrent debits of one wallet queue here, so the balance check below sees
        // every earlier debit, and a repeat of the same request sees the first one's answer.
        Wallet wallet = wallets.findByIdForUpdate(command.playerId())
                .orElseThrow(() -> new WalletNotFoundException(command.playerId()));

        Optional<WalletRequestEvent> previous = requestLog.find(command.requestId());
        if (previous.isPresent()) {
            previous.get().requireSameRequest(RequestKind.DEBIT, command.playerId(), command.amount());
            eventPublisher.publish(List.of(previous.get().replay()));
            return Outcome.REPEATED_REQUEST;
        }

        DebitOutcome result = wallet.debit(command.requestId(), command.amount(), command.reason(), clock.instant());
        if (result == DebitOutcome.DEBITED) {
            wallets.save(wallet);
        }
        List<DomainEvent> events = wallet.pullDomainEvents();
        RequestAnswers.record(requestLog, events);
        eventPublisher.publish(events);
        return result == DebitOutcome.DEBITED ? Outcome.DEBITED : Outcome.REJECTED;
    }
}
