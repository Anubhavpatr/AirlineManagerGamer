package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryHomeDashboardRepository;
import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.WalletBalancesChangedFact;
import com.airlinemanager.homeview.application.port.in.WalletOpenedFact;
import com.airlinemanager.homeview.application.service.ProjectWalletService;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.WalletSection;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** WalletCredited / WalletDebited replace the balances, guarded by wallet_event_at. */
class ProjectWalletServiceTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final WalletSection OPENED = new WalletSection(5_000_000, 100, 0, 0);
    static final WalletSection AFTER_DEBIT = new WalletSection(4_000_000, 100, 0, 0);
    static final WalletSection AFTER_CREDIT = new WalletSection(4_000_000, 105, 0, 0);

    final InMemoryHomeDashboardRepository dashboards = new InMemoryHomeDashboardRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectWalletService wallets = new ProjectWalletService(dashboards, inbox,
            Clock.fixed(T0.plusSeconds(3600), ZoneOffset.UTC));
    final PlayerId id = new PlayerId(UUID.randomUUID());

    WalletBalancesChangedFact changed(Instant at, WalletSection balances) {
        return new WalletBalancesChangedFact(UUID.randomUUID(), at, id, balances);
    }

    WalletSection projected() {
        return dashboards.findById(id).orElseThrow().wallet().orElseThrow();
    }

    @Test
    void creditsAndDebitsReplaceTheBalances() {
        wallets.walletOpened(new WalletOpenedFact(UUID.randomUUID(), T0, id, OPENED));

        assertThat(wallets.walletBalancesChanged(changed(T0.plusSeconds(10), AFTER_DEBIT)))
                .isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(projected()).isEqualTo(AFTER_DEBIT);
        assertThat(wallets.walletBalancesChanged(changed(T0.plusSeconds(20), AFTER_CREDIT)))
                .isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(projected()).isEqualTo(AFTER_CREDIT);
        assertThat(dashboards.findById(id).orElseThrow().walletEventAt()).contains(T0.plusSeconds(20));
    }

    @Test
    void aChangeBeforeTheOpeningIsProjectedAndTheLateOpeningIsStale() {
        assertThat(wallets.walletBalancesChanged(changed(T0.plusSeconds(10), AFTER_DEBIT)))
                .isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(wallets.walletOpened(new WalletOpenedFact(UUID.randomUUID(), T0, id, OPENED)))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(projected()).isEqualTo(AFTER_DEBIT);
    }

    @Test
    void anOlderChangeReplayedLaterIsStale() {
        wallets.walletBalancesChanged(changed(T0.plusSeconds(20), AFTER_CREDIT));

        assertThat(wallets.walletBalancesChanged(changed(T0.plusSeconds(10), AFTER_DEBIT)))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(projected()).isEqualTo(AFTER_CREDIT);
        assertThat(dashboards.saves).isEqualTo(1);
    }

    @Test
    void duplicateDeliveryIsDropped() {
        WalletBalancesChangedFact fact = changed(T0.plusSeconds(10), AFTER_DEBIT);
        wallets.walletBalancesChanged(fact);

        assertThat(wallets.walletBalancesChanged(fact)).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(dashboards.saves).isEqualTo(1);
    }
}
