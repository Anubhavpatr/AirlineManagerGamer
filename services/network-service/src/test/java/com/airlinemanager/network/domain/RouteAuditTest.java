package com.airlinemanager.network.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.domain.event.AuditPaymentRequested;
import com.airlinemanager.network.domain.event.AuditRefundRequested;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PaymentOutcome;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteAudit;
import com.airlinemanager.network.domain.model.RouteQuote;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static com.airlinemanager.network.domain.Fixtures.AUDIT_PRICING;
import static com.airlinemanager.network.domain.Fixtures.DEMAND;
import static com.airlinemanager.network.domain.Fixtures.DXB_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.JFK_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.ROUTE_PRICING;
import static com.airlinemanager.network.domain.Fixtures.SHJ_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.T0;
import static com.airlinemanager.network.domain.Fixtures.player;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteAuditTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final CancelReason NO_FUNDS = new CancelReason(CancelReason.INSUFFICIENT_FUNDS);

    final PlayerId player = player();
    final HubId hub = HubId.newId();
    final RequestId debit = RequestId.newId();
    final Instant later = T0.plusSeconds(5);

    RouteAudit pendingAudit() {
        RouteAudit audit = RouteAudit.request(AuditId.newId(), player, hub, DXB_PROFILE.market(), JFK_PROFILE.market(),
                ROUTE_PRICING, AUDIT_PRICING, debit, T0);
        audit.pullDomainEvents();
        return audit;
    }

    @Test
    void requestChargesTenThousandPerStarAndWaitsForPayment() {
        AuditId id = AuditId.newId();

        RouteAudit audit = RouteAudit.request(id, player, hub, DXB_PROFILE.market(), JFK_PROFILE.market(),
                ROUTE_PRICING, AUDIT_PRICING, debit, T0);

        assertThat(audit.status()).isEqualTo(AuditStatus.PENDING_PAYMENT);
        assertThat(audit.cost()).isEqualTo(Money.cash(50_000)); // JFK: 5 stars
        assertThat(audit.distanceKm()).isEqualTo(DXB_PROFILE.ref().location().distanceKmTo(JFK_PROFILE.ref().location()));
        assertThat(audit.result()).isEmpty();
        assertThat(audit.pullDomainEvents()).singleElement().isInstanceOfSatisfying(AuditPaymentRequested.class, p -> {
            assertThat(p.auditId()).isEqualTo(id);
            assertThat(p.requestId()).isEqualTo(debit);
            assertThat(p.amount()).isEqualTo(Money.cash(50_000));
        });
    }

    @Test
    void anAuditObeysTheRouteRules() {
        assertThatThrownBy(() -> RouteAudit.request(AuditId.newId(), player, hub, DXB_PROFILE.market(),
                DXB_PROFILE.market(), ROUTE_PRICING, AUDIT_PRICING, debit, T0)).isInstanceOf(SameAirportException.class);
        assertThatThrownBy(() -> RouteAudit.request(AuditId.newId(), player, hub, DXB_PROFILE.market(),
                SHJ_PROFILE.market(), ROUTE_PRICING, AUDIT_PRICING, debit, T0)).isInstanceOf(TooCloseException.class);
    }

    @Test
    void confirmedPaymentCompletesTheAuditWithItsResult() {
        RouteAudit audit = pendingAudit();
        RouteQuote quote = ROUTE_PRICING.quote(audit.distanceKm(), 3);

        assertThat(audit.confirmPayment(debit, quote, DEMAND, later)).isEqualTo(PaymentOutcome.OPENED);

        assertThat(audit.status()).isEqualTo(AuditStatus.COMPLETED);
        assertThat(audit.completedAt()).contains(later);
        AuditResult result = audit.result().orElseThrow();
        assertThat(result.distanceKm()).isEqualTo(audit.distanceKm());
        assertThat(result.routeCategory()).isEqualTo(9); // min(DXB 10, JFK 9)
        assertThat(result.trafficStars()).isEqualTo(5);
        assertThat(result.taxPerFlight()).isEqualTo(3_600); // the destination's
        assertThat(result.demand()).isEqualTo(DEMAND.estimate(DXB_PROFILE.market(), JFK_PROFILE.market(),
                audit.distanceKm()));
        assertThat(result.quote()).isEqualTo(quote);
        assertThat(result.quote().discountPercent()).isEqualTo(43);
        assertThat(audit.pullDomainEvents()).isEmpty(); // audits publish no events

        assertThat(audit.confirmPayment(debit, null, DEMAND, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
    }

    @Test
    void aQuoteForAnotherRouteIsRefused() {
        RouteAudit audit = pendingAudit();
        assertThatThrownBy(() -> audit.confirmPayment(debit, ROUTE_PRICING.quote(123, 0), DEMAND, later))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void rejectedPaymentCancelsTheAudit() {
        RouteAudit audit = pendingAudit();

        assertThat(audit.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.CANCELLED);
        assertThat(audit.status()).isEqualTo(AuditStatus.CANCELLED);
        assertThat(audit.cancelReason()).contains(NO_FUNDS);
        assertThat(audit.result()).isEmpty();
        assertThat(audit.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
    }

    @Test
    void anOverdueAuditIsCancelledAndALatePaymentRefundedOnce() {
        RouteAudit audit = pendingAudit();
        assertThat(audit.cancelIfPaymentOverdue(T0.plus(TIMEOUT), TIMEOUT)).isTrue();

        assertThat(audit.confirmPayment(debit, null, DEMAND, later)).isEqualTo(PaymentOutcome.REFUND_REQUESTED);
        assertThat(audit.confirmPayment(debit, null, DEMAND, later)).isEqualTo(PaymentOutcome.NO_CHANGE);

        assertThat(audit.status()).isEqualTo(AuditStatus.CANCELLED);
        assertThat(audit.pullDomainEvents()).singleElement().isInstanceOfSatisfying(AuditRefundRequested.class, r -> {
            assertThat(r.refundRequestId()).isEqualTo(audit.refundRequestId().orElseThrow()).isNotEqualTo(debit);
            assertThat(r.amount()).isEqualTo(Money.cash(50_000));
        });
    }

    @Test
    void anotherRequestIdIsRefused() {
        RouteAudit audit = pendingAudit();
        assertThatThrownBy(() -> audit.rejectPayment(RequestId.newId(), NO_FUNDS, later))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void restoreChecksConsistency() {
        assertThatThrownBy(() -> RouteAudit.restore(AuditId.newId(), player, hub, DXB_PROFILE.market(),
                JFK_PROFILE.market(), 11_000, Money.cash(50_000), debit, AuditStatus.COMPLETED, null, null, T0, later,
                null, null)).isInstanceOf(InvariantViolationException.class); // completed without a result
    }
}
