package com.airlinemanager.wallet.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.application.port.in.GetCashFlowHistoryQuery;
import com.airlinemanager.wallet.application.port.in.GetCashFlowSummaryQuery;
import com.airlinemanager.wallet.application.port.in.GetWalletQuery;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase;
import com.airlinemanager.wallet.application.port.out.ProcessedEvents;
import com.airlinemanager.wallet.application.port.out.WalletMovementHistory;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.application.service.CreditWalletService;
import com.airlinemanager.wallet.application.service.DebitWalletService;
import com.airlinemanager.wallet.application.service.GetCashFlowHistoryService;
import com.airlinemanager.wallet.application.service.GetCashFlowSummaryService;
import com.airlinemanager.wallet.application.service.GetWalletService;
import com.airlinemanager.wallet.application.service.OpenWalletForPlayerService;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(StartingBalancesProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Fails startup if a currency is missing or negative. */
    @Bean
    StartingBalances startingBalances(StartingBalancesProperties properties) {
        return StartingBalances.of(properties.startingBalances());
    }

    @Bean
    OpenWalletForPlayerUseCase openWalletForPlayerUseCase(WalletRepository wallets,
                                                          ProcessedEvents processedEvents,
                                                          DomainEventPublisher eventPublisher,
                                                          StartingBalances startingBalances,
                                                          Clock clock) {
        return new OpenWalletForPlayerService(wallets, processedEvents, eventPublisher, startingBalances, clock);
    }

    @Bean
    GetWalletQuery getWalletQuery(WalletRepository wallets) {
        return new GetWalletService(wallets);
    }

    @Bean
    CreditWalletUseCase creditWalletUseCase(WalletRepository wallets, WalletRequestLog requestLog,
                                            ProcessedEvents processedEvents, DomainEventPublisher eventPublisher,
                                            Clock clock) {
        return new CreditWalletService(wallets, requestLog, processedEvents, eventPublisher, clock);
    }

    @Bean
    DebitWalletUseCase debitWalletUseCase(WalletRepository wallets, WalletRequestLog requestLog,
                                          ProcessedEvents processedEvents, DomainEventPublisher eventPublisher,
                                          Clock clock) {
        return new DebitWalletService(wallets, requestLog, processedEvents, eventPublisher, clock);
    }

    @Bean
    GetCashFlowHistoryQuery getCashFlowHistoryQuery(WalletMovementHistory history) {
        return new GetCashFlowHistoryService(history);
    }

    @Bean
    GetCashFlowSummaryQuery getCashFlowSummaryQuery(WalletMovementHistory history, Clock clock) {
        return new GetCashFlowSummaryService(history, clock);
    }
}
