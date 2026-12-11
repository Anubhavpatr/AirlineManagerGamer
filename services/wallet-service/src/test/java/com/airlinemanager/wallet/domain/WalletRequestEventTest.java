package com.airlinemanager.wallet.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.RequestKind;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Request ids, reasons, and the answers a wallet gives to credit and debit requests. */
class WalletRequestEventTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Map<Currency, Money> BALANCES = StartingBalances.of(Map.of(
            CASH, 4_000_000L, CREDITS, 100L, PRESTIGE, 0L, RESEARCH_POINTS, 0L)).balances();

    final PlayerId player = new PlayerId(UUID.randomUUID());
    final RequestId request = new RequestId(UUID.randomUUID());
    final Reason reason = new Reason("route.open");
    final Money amount = new Money(CASH, 1_000_000);

    @Test
    void replayKeepsEveryFactButTheEventId() {
        WalletDebited debited = new WalletDebited(UUID.randomUUID(), T0, player, request, amount, reason, BALANCES);

        WalletDebited replay = debited.replay();

        assertThat(replay.eventId()).isNotEqualTo(debited.eventId());
        assertThat(replay).usingRecursiveComparison().ignoringFields("eventId").isEqualTo(debited);
    }

    @Test
    void everyAnswerReplaysAsItsOwnType() {
        WalletRequestEvent credited = new WalletCredited(UUID.randomUUID(), T0, player, request, amount, reason, BALANCES);
        WalletRequestEvent rejected = new WalletDebitRejected(UUID.randomUUID(), T0, player, request, amount, reason,
                BALANCES, WalletDebitRejected.INSUFFICIENT_FUNDS);

        assertThat(credited.replay()).isInstanceOf(WalletCredited.class);
        assertThat(credited.requestKind()).isEqualTo(RequestKind.CREDIT);
        assertThat(rejected.replay()).isInstanceOfSatisfying(WalletDebitRejected.class,
                r -> assertThat(r.rejectionCode()).isEqualTo("wallet.insufficient_funds"));
        assertThat(rejected.requestKind()).isEqualTo(RequestKind.DEBIT);
    }

    @Test
    void theSameRequestMayBeRepeatedButADifferentOneMayNotReuseTheId() {
        WalletRequestEvent debited = new WalletDebited(UUID.randomUUID(), T0, player, request, amount, reason, BALANCES);

        assertThatCode(() -> debited.requireSameRequest(RequestKind.DEBIT, player, amount)).doesNotThrowAnyException();
        assertThatThrownBy(() -> debited.requireSameRequest(RequestKind.CREDIT, player, amount))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.request_id_reused"));
        assertThatThrownBy(() -> debited.requireSameRequest(RequestKind.DEBIT, new PlayerId(UUID.randomUUID()), amount))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> debited.requireSameRequest(RequestKind.DEBIT, player, new Money(CASH, 1)))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void answersCarryEveryCurrency() {
        Map<Currency, Money> partial = new EnumMap<>(Currency.class);
        partial.put(CASH, amount);

        assertThatThrownBy(() -> new WalletCredited(UUID.randomUUID(), T0, player, request, amount, reason, partial))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void requestIdMustBeAUuid() {
        assertThat(RequestId.of(request.toString())).isEqualTo(request);
        assertThatThrownBy(() -> RequestId.of("route-42"))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.invalid_request_id"));
        assertThatThrownBy(() -> RequestId.of(null)).isInstanceOf(InvariantViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"route.open", "route.close", "reward.daily_login", "admin"})
    void reasonIsALowercaseDottedCode(String value) {
        assertThat(new Reason(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "Route.Open", "route open", ".route", "route.", "route..open", "1route"})
    void otherReasonsAreRejected(String value) {
        assertThatThrownBy(() -> new Reason(value))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.invalid_reason"));
    }

    @Test
    void reasonHasAMaximumLength() {
        assertThatThrownBy(() -> new Reason("a".repeat(Reason.MAX_LENGTH + 1))).isInstanceOf(InvariantViolationException.class);
        assertThat(new Reason("a".repeat(Reason.MAX_LENGTH)).value()).hasSize(Reason.MAX_LENGTH);
    }
}
