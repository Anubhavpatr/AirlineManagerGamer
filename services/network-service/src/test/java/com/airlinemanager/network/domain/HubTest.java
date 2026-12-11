package com.airlinemanager.network.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.domain.event.HubOpened;
import com.airlinemanager.network.domain.event.HubPaymentRequested;
import com.airlinemanager.network.domain.event.HubPurchaseCancelled;
import com.airlinemanager.network.domain.event.HubRefundRequested;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PaymentOutcome;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.network.domain.Fixtures.DXB_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.LHR_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.T0;
import static com.airlinemanager.network.domain.Fixtures.player;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final CancelReason NO_FUNDS = new CancelReason(CancelReason.INSUFFICIENT_FUNDS);

    final PlayerId player = player();
    final RequestId debit = RequestId.newId();
    final Instant later = T0.plusSeconds(5);

    Hub pendingHub() {
        Hub hub = Hub.requestPurchase(HubId.newId(), player, LHR_PROFILE, Money.cash(1_300_000), debit, T0);
        hub.pullDomainEvents();
        return hub;
    }

    @Test
    void theFreeHubIsActiveAtOnceAndAsksTheWalletForNothing() {
        HubId id = HubId.newId();

        Hub hub = Hub.openFree(id, player, DXB_PROFILE, T0);

        assertThat(hub.status()).isEqualTo(HubStatus.ACTIVE);
        assertThat(hub.isActive()).isTrue();
        assertThat(hub.free()).isTrue();
        assertThat(hub.price()).isEqualTo(Money.cash(0));
        assertThat(hub.debitRequestId()).isEmpty();
        assertThat(hub.activeAt()).contains(T0);
        List<DomainEvent> events = hub.pullDomainEvents();
        assertThat(events).singleElement().isInstanceOfSatisfying(HubOpened.class, opened -> {
            assertThat(opened.hubId()).isEqualTo(id);
            assertThat(opened.playerId()).isEqualTo(player);
            assertThat(opened.airport()).isEqualTo(DXB_PROFILE.ref());
            assertThat(opened.runwayCategory()).isEqualTo(10);
            assertThat(opened.free()).isTrue();
            assertThat(opened.price()).isEqualTo(Money.cash(0));
        });
    }

    @Test
    void aFreeHubHasNoPaymentToConfirm() {
        Hub hub = Hub.openFree(HubId.newId(), player, DXB_PROFILE, T0);
        assertThatThrownBy(() -> hub.confirmPayment(debit, later))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", Hub.REQUEST_MISMATCH);
    }

    @Test
    void aPaidHubWaitsForPaymentAndAsksTheWallet() {
        Hub hub = Hub.requestPurchase(HubId.newId(), player, LHR_PROFILE, Money.cash(1_300_000), debit, T0);

        assertThat(hub.status()).isEqualTo(HubStatus.PENDING_PAYMENT);
        assertThat(hub.isActive()).isFalse();
        assertThat(hub.free()).isFalse();
        assertThat(hub.pullDomainEvents()).singleElement().isInstanceOfSatisfying(HubPaymentRequested.class, p -> {
            assertThat(p.requestId()).isEqualTo(debit);
            assertThat(p.amount()).isEqualTo(Money.cash(1_300_000));
        });
        assertThatThrownBy(() -> Hub.requestPurchase(HubId.newId(), player, LHR_PROFILE, Money.cash(0), debit, T0))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void confirmedPaymentActivatesTheHubOnce() {
        Hub hub = pendingHub();

        assertThat(hub.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.OPENED);
        assertThat(hub.status()).isEqualTo(HubStatus.ACTIVE);
        assertThat(hub.activeAt()).contains(later);
        assertThat(hub.pullDomainEvents()).singleElement().isInstanceOfSatisfying(HubOpened.class, e -> {
            assertThat(e.free()).isFalse();
            assertThat(e.price()).isEqualTo(Money.cash(1_300_000));
        });

        assertThat(hub.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(hub.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(hub.pullDomainEvents()).isEmpty();
    }

    @Test
    void rejectedPaymentCancelsThePurchase() {
        Hub hub = pendingHub();

        assertThat(hub.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.CANCELLED);

        assertThat(hub.status()).isEqualTo(HubStatus.CANCELLED);
        assertThat(hub.cancelReason()).contains(NO_FUNDS);
        assertThat(hub.pullDomainEvents()).singleElement().isInstanceOfSatisfying(HubPurchaseCancelled.class, e -> {
            assertThat(e.iata()).isEqualTo(LHR_PROFILE.iata());
            assertThat(e.reason()).isEqualTo(NO_FUNDS);
        });
    }

    @Test
    void anotherRequestIdIsRefused() {
        Hub hub = pendingHub();
        assertThatThrownBy(() -> hub.confirmPayment(RequestId.newId(), later))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void anOverduePaymentIsCancelledAndALatePaymentRefundedOnce() {
        Hub hub = pendingHub();
        assertThat(hub.cancelIfPaymentOverdue(T0.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
        assertThat(hub.cancelIfPaymentOverdue(T0.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(hub.cancelReason()).contains(CancelReason.TIMEOUT);
        hub.pullDomainEvents();

        assertThat(hub.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.REFUND_REQUESTED);
        assertThat(hub.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.NO_CHANGE);

        assertThat(hub.status()).isEqualTo(HubStatus.CANCELLED);
        assertThat(hub.pullDomainEvents()).singleElement().isInstanceOfSatisfying(HubRefundRequested.class, r -> {
            assertThat(r.refundRequestId()).isEqualTo(hub.refundRequestId().orElseThrow()).isNotEqualTo(debit);
            assertThat(r.amount()).isEqualTo(Money.cash(1_300_000));
        });
    }

    @Test
    void restoreChecksConsistency() {
        assertThatThrownBy(() -> Hub.restore(HubId.newId(), player, DXB_PROFILE, Money.cash(0), true, debit,
                HubStatus.ACTIVE, null, null, T0, T0, null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Hub.restore(HubId.newId(), player, DXB_PROFILE, Money.cash(5), false, debit,
                HubStatus.CANCELLED, null, null, T0, null, T0)).isInstanceOf(InvariantViolationException.class);
        Hub restored = Hub.restore(HubId.newId(), player, DXB_PROFILE, Money.cash(5), false, debit,
                HubStatus.PENDING_PAYMENT, null, null, T0, null, null);
        assertThat(restored.pullDomainEvents()).isEmpty();
        assertThat(restored.isOwnedBy(player)).isTrue();
        assertThat(restored.isOwnedBy(player())).isFalse();
    }
}
