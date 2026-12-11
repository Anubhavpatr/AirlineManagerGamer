package com.airlinemanager.wallet.application.service;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.wallet.application.port.in.CreditWalletCommand;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.out.ProcessedEvents;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import com.airlinemanager.wallet.domain.model.RequestKind;
import com.airlinemanager.wallet.domain.model.Wallet;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

public class CreditWalletService implements CreditWalletUseCase {

    private final WalletRepository wallets;
    private final WalletRequestLog requestLog;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public CreditWalletService(WalletRepository wallets, WalletRequestLog requestLog, ProcessedEvents processedEvents,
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
    public Outcome credit(CreditWalletCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        // Lock first: a repeat of the same request waits here until the first one has committed.
        Wallet wallet = wallets.findByIdForUpdate(command.playerId())
                .orElseThrow(() -> new WalletNotFoundException(command.playerId()));

        Optional<WalletRequestEvent> previous = requestLog.find(command.requestId());
        if (previous.isPresent()) {
            previous.get().requireSameRequest(RequestKind.CREDIT, command.playerId(), command.amount());
            eventPublisher.publish(List.of(previous.get().replay()));
            return Outcome.REPEATED_REQUEST;
        }

        wallet.credit(command.requestId(), command.amount(), command.reason(), clock.instant());
        wallets.save(wallet);
        List<DomainEvent> events = wallet.pullDomainEvents();
        RequestAnswers.record(requestLog, events);
        eventPublisher.publish(events);
        return Outcome.CREDITED;
    }
}
