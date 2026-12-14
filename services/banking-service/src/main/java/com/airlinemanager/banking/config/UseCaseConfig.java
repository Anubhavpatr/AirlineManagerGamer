package com.airlinemanager.banking.config;

import com.airlinemanager.banking.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.banking.application.port.in.ChargeInstallmentsUseCase;
import com.airlinemanager.banking.application.port.in.GetBanksQuery;
import com.airlinemanager.banking.application.port.in.GetLoansQuery;
import com.airlinemanager.banking.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.banking.application.port.in.QuoteLoanQuery;
import com.airlinemanager.banking.application.port.in.RepayLoanUseCase;
import com.airlinemanager.banking.application.port.in.ReplicateUnlockedBanksUseCase;
import com.airlinemanager.banking.application.port.in.ShortenLoanUseCase;
import com.airlinemanager.banking.application.port.in.ExtendLoanUseCase;
import com.airlinemanager.banking.application.port.in.TakeLoanUseCase;
import com.airlinemanager.banking.application.port.in.TimeOutPaymentsUseCase;
import com.airlinemanager.banking.application.port.in.GetRatingQuery;
import com.airlinemanager.banking.application.port.in.JudgeForecastsUseCase;
import com.airlinemanager.banking.application.port.in.QuoteMarketLoanQuery;
import com.airlinemanager.banking.application.port.in.RecordStructuralProfitUseCase;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanUseCase;
import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.application.port.out.MarketForecasts;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.application.service.GetRatingService;
import com.airlinemanager.banking.application.service.JudgeForecastsService;
import com.airlinemanager.banking.application.service.QuoteMarketLoanService;
import com.airlinemanager.banking.application.service.RecordStructuralProfitService;
import com.airlinemanager.banking.application.service.TakeMarketLoanService;
import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.ProcessedEvents;
import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.application.service.CacheGameClockService;
import com.airlinemanager.banking.application.service.GetBanksService;
import com.airlinemanager.banking.application.service.GetLoansService;
import com.airlinemanager.banking.application.service.HandleWalletAnswerService;
import com.airlinemanager.banking.application.service.InstallmentService;
import com.airlinemanager.banking.application.service.PaymentTimeoutService;
import com.airlinemanager.banking.application.service.QuoteLoanService;
import com.airlinemanager.banking.application.service.RepayLoanService;
import com.airlinemanager.banking.application.service.ReplicateUnlockedBanksService;
import com.airlinemanager.banking.application.service.ShortenLoanService;
import com.airlinemanager.banking.application.service.ExtendLoanService;
import com.airlinemanager.banking.application.service.TakeLoanService;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(BankingProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    GetBanksQuery getBanksQuery(BankCatalogue catalogue, UnlockedBanks unlocked, LoanRepository loans,
                                GameClockRepository clocks, Clock clock) {
        return new GetBanksService(catalogue, unlocked, loans, clocks, clock);
    }

    @Bean
    QuoteLoanQuery quoteLoanQuery(BankCatalogue catalogue, GameClockRepository clocks, Clock clock) {
        return new QuoteLoanService(catalogue, clocks, clock);
    }

    @Bean
    TakeLoanUseCase takeLoanUseCase(BankCatalogue catalogue, UnlockedBanks unlocked, LoanRepository loans,
                                    GameClockRepository clocks, DomainEventPublisher eventPublisher, Clock clock) {
        return new TakeLoanService(catalogue, unlocked, loans, clocks, eventPublisher, clock);
    }

    @Bean
    GetLoansQuery getLoansQuery(LoanRepository loans) {
        return new GetLoansService(loans);
    }

    @Bean
    RepayLoanUseCase repayLoanUseCase(LoanRepository loans, DomainEventPublisher eventPublisher, Clock clock) {
        return new RepayLoanService(loans, eventPublisher, clock);
    }

    @Bean
    ShortenLoanUseCase shortenLoanUseCase(LoanRepository loans, DomainEventPublisher eventPublisher, Clock clock) {
        return new ShortenLoanService(loans, eventPublisher, clock);
    }

    @Bean
    ExtendLoanUseCase extendLoanUseCase(LoanRepository loans, BankCatalogue banks, DomainEventPublisher eventPublisher,
                                        Clock clock) {
        return new ExtendLoanService(loans, banks, eventPublisher, clock);
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(LoanRepository loans, ProcessedEvents processedEvents,
                                                        DomainEventPublisher eventPublisher, GameClockRepository clocks,
                                                        Clock clock) {
        return new HandleWalletAnswerService(loans, processedEvents, eventPublisher, clocks, clock);
    }

    @Bean
    ReplicateUnlockedBanksUseCase replicateUnlockedBanksUseCase(UnlockedBanks unlocked, BankCatalogue catalogue,
                                                                ProcessedEvents processedEvents) {
        return new ReplicateUnlockedBanksService(unlocked, catalogue, processedEvents);
    }

    @Bean
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    @Bean
    ChargeInstallmentsUseCase chargeInstallmentsUseCase(LoanRepository loans, GameClockRepository clocks,
                                                        DomainEventPublisher eventPublisher, Clock clock) {
        return new InstallmentService(loans, clocks, eventPublisher, clock);
    }

    @Bean
    TimeOutPaymentsUseCase timeOutPaymentsUseCase(LoanRepository loans, GameClockRepository clocks,
                                                  DomainEventPublisher eventPublisher, Clock clock,
                                                  BankingProperties p) {
        return new PaymentTimeoutService(loans, clocks, eventPublisher, clock, p.paymentTimeout());
    }

    // --- round 12 part 2: market loans, the credit rating, the structural profit replica (ADR 0042) -------

    @Bean
    GetRatingQuery getRatingQuery(CreditRatings ratings, MarketForecasts forecasts, LoanRepository loans, Clock clock) {
        return new GetRatingService(ratings, forecasts, loans, clock);
    }

    @Bean
    QuoteMarketLoanQuery quoteMarketLoanQuery(BankCatalogue catalogue, UnlockedBanks unlocked, LoanRepository loans,
                                              CreditRatings ratings, StructuralProfits profits,
                                              GameClockRepository clocks, Clock clock) {
        return new QuoteMarketLoanService(catalogue, unlocked, loans, ratings, profits, clocks, clock);
    }

    @Bean
    @SuppressWarnings("java:S107")
    TakeMarketLoanUseCase takeMarketLoanUseCase(BankCatalogue catalogue, UnlockedBanks unlocked, LoanRepository loans,
                                                CreditRatings ratings, MarketForecasts forecasts,
                                                StructuralProfits profits, GameClockRepository clocks,
                                                DomainEventPublisher eventPublisher, Clock clock) {
        return new TakeMarketLoanService(catalogue, unlocked, loans, ratings, forecasts, profits, clocks,
                eventPublisher, clock);
    }

    @Bean
    RecordStructuralProfitUseCase recordStructuralProfitUseCase(StructuralProfits profits,
                                                                ProcessedEvents processedEvents) {
        return new RecordStructuralProfitService(profits, processedEvents);
    }

    @Bean
    JudgeForecastsUseCase judgeForecastsUseCase(CreditRatings ratings, MarketForecasts forecasts,
                                                StructuralProfits profits, Clock clock) {
        return new JudgeForecastsService(ratings, forecasts, profits, clock);
    }
}
