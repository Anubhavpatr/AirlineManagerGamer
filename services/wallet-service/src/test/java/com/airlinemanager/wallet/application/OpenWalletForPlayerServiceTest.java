package com.airlinemanager.wallet.application;

import com.airlinemanager.wallet.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.wallet.application.InMemoryFakes.InMemoryWalletRepository;
import com.airlinemanager.wallet.application.InMemoryFakes.RecordingDomainEventPublisher;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerCommand;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase.Outcome;
import com.airlinemanager.wallet.application.port.in.WalletView;
import com.airlinemanager.wallet.application.service.GetWalletService;
import com.airlinemanager.wallet.application.service.OpenWalletForPlayerService;
import com.airlinemanager.wallet.domain.event.WalletOpened;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenWalletForPlayerServiceTest {

    static final Instant NOW = Instant.parse("2026-12-11T04:14:51Z");
    static final StartingBalances START = StartingBalances.of(Map.of(
            CASH, 5_000_000L, CREDITS, 100L, PRESTIGE, 0L, RESEARCH_POINTS, 0L));

    final InMemoryWalletRepository wallets = new InMemoryWalletRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingDomainEventPublisher publisher = new RecordingDomainEventPublisher();
    final OpenWalletForPlayerService service = new OpenWalletForPlayerService(
            wallets, inbox, publisher, START, Clock.fixed(NOW, ZoneOffset.UTC));
    final GetWalletService get = new GetWalletService(wallets);
    final PlayerId id = new PlayerId(UUID.randomUUID());

    @Test
    void opensWalletWithStartingBalancesAndPublishesWalletOpened() {
        assertThat(service.openWallet(new OpenWalletForPlayerCommand(UUID.randomUUID(), id))).isEqualTo(Outcome.OPENED);

        WalletView view = get.getWallet(id);
        assertThat(view.amount(CASH)).isEqualTo(5_000_000);
        assertThat(view.amount(CREDITS)).isEqualTo(100);
        assertThat(wallets.locks).containsExactly("open:" + id);
        assertThat(publisher.published).singleElement().isInstanceOf(WalletOpened.class);
    }

    @Test
    void duplicateDeliveryIsDropped() {
        UUID eventId = UUID.randomUUID();
        service.openWallet(new OpenWalletForPlayerCommand(eventId, id));

        assertThat(service.openWallet(new OpenWalletForPlayerCommand(eventId, id))).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(publisher.published).hasSize(1);
    }

    @Test
    void secondEventForAPlayerWithAWalletChangesNothing() {
        service.openWallet(new OpenWalletForPlayerCommand(UUID.randomUUID(), id));

        assertThat(service.openWallet(new OpenWalletForPlayerCommand(UUID.randomUUID(), id)))
                .isEqualTo(Outcome.WALLET_ALREADY_EXISTS);
        assertThat(publisher.published).hasSize(1);
    }

    @Test
    void unknownWalletIsNotFound() {
        assertThatThrownBy(() -> get.getWallet(id)).isInstanceOf(WalletNotFoundException.class);
    }
}
