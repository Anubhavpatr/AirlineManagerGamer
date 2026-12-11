package com.airlinemanager.wallet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerCommand;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase;
import com.airlinemanager.wallet.application.port.out.ProcessedEvents;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import com.airlinemanager.wallet.domain.model.Wallet;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class OpenWalletForPlayerService implements OpenWalletForPlayerUseCase {

    private final WalletRepository wallets;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final StartingBalances startingBalances;
    private final Clock clock;

    public OpenWalletForPlayerService(WalletRepository wallets, ProcessedEvents processedEvents,
                                      DomainEventPublisher eventPublisher, StartingBalances startingBalances,
                                      Clock clock) {
        this.wallets = wallets;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.startingBalances = startingBalances;
        this.clock = clock;
    }

    /** Inbox entry, wallet rows and outbox row commit together, or none of them does. */
    @Override
    @Transactional
    public Outcome openWallet(OpenWalletForPlayerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        wallets.lockForOpening(command.playerId());
        if (wallets.exists(command.playerId())) {
            return Outcome.WALLET_ALREADY_EXISTS;
        }

        Wallet wallet = Wallet.open(command.playerId(), startingBalances, clock.instant());
        wallets.save(wallet);
        eventPublisher.publish(wallet.pullDomainEvents());
        return Outcome.OPENED;
    }
}
