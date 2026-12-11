package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.WalletBalancesChangedFact;
import com.airlinemanager.homeview.application.port.in.WalletOpenedFact;
import com.airlinemanager.homeview.domain.model.WalletSection;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parsing of wallet events, without Kafka or Spring. */
class WalletEventsListenerTest {

    final List<WalletOpenedFact> opened = new ArrayList<>();
    final List<WalletBalancesChangedFact> changed = new ArrayList<>();
    final ProjectWalletUseCase projectWallet = new ProjectWalletUseCase() {
        @Override
        public ProjectionOutcome walletOpened(WalletOpenedFact fact) {
            opened.add(fact);
            return ProjectionOutcome.APPLIED;
        }

        @Override
        public ProjectionOutcome walletBalancesChanged(WalletBalancesChangedFact fact) {
            changed.add(fact);
            return ProjectionOutcome.APPLIED;
        }
    };
    final WalletEventsListener listener = new WalletEventsListener(projectWallet,
            new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    final UUID eventId = UUID.randomUUID();
    final String playerId = UUID.randomUUID().toString();

    String event(String type, String balances, String extra) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"Wallet","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"wallet-service",
                 "payload":{"playerId":"%s","balances":%s%s}}
                """.formatted(eventId, type, playerId, playerId, balances, extra);
    }

    static final String BALANCES = """
            {"CASH":4000000,"CREDITS":100,"PRESTIGE":2800,"RESEARCH_POINTS":0}""";
    static final String REQUEST_FIELDS = """
            ,"requestId":"0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11","currency":"CASH","amount":1000000,"reason":"route.open\"""";

    void receive(String value) throws JsonProcessingException {
        listener.onWalletEvent(new ConsumerRecord<>(SourceEvents.WALLET_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void walletDebitedReplacesTheBalances() throws Exception {
        receive(event("wallet.WalletDebited", BALANCES, REQUEST_FIELDS));

        assertThat(opened).isEmpty();
        assertThat(changed).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.occurredAt()).isEqualTo(Instant.parse("2026-12-11T04:14:51Z"));
            assertThat(f.playerId().toString()).isEqualTo(playerId);
            assertThat(f.balances()).isEqualTo(new WalletSection(4_000_000, 100, 2_800, 0));
        });
    }

    @Test
    void walletCreditedReplacesTheBalances() throws Exception {
        receive(event("wallet.WalletCredited", BALANCES, REQUEST_FIELDS));

        assertThat(changed).singleElement()
                .satisfies(f -> assertThat(f.balances().prestige()).isEqualTo(2_800));
    }

    @Test
    void walletOpenedStillOpens() throws Exception {
        receive(event("wallet.WalletOpened", BALANCES, ""));

        assertThat(changed).isEmpty();
        assertThat(opened).singleElement().satisfies(f -> assertThat(f.balances().cash()).isEqualTo(4_000_000));
    }

    @Test
    void walletDebitRejectedChangesNothingAndIsIgnored() throws Exception {
        receive(event("wallet.WalletDebitRejected", BALANCES, REQUEST_FIELDS + ",\"rejectionCode\":\"wallet.insufficient_funds\""));

        assertThat(opened).isEmpty();
        assertThat(changed).isEmpty();
    }

    @Test
    void aMissingCurrencyIsUnprocessable() {
        assertThatThrownBy(() -> receive(event("wallet.WalletDebited", "{\"CASH\":1}", REQUEST_FIELDS)))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessageContaining("wallet.WalletDebited");
        assertThatThrownBy(() -> receive(event("wallet.WalletCredited", "null", REQUEST_FIELDS)))
                .isInstanceOf(UnprocessableEventException.class);
        assertThat(changed).isEmpty();
    }
}
