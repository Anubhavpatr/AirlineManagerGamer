package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
import com.airlinemanager.homeview.application.port.in.WalletBalancesChangedFact;
import com.airlinemanager.homeview.application.port.in.WalletOpenedFact;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.WalletSection;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * Projects {@code wallet.wallet.events.v1} into the dashboard's wallet section. WalletOpened,
 * WalletCredited and WalletDebited v1 all carry {@code playerId} and the full {@code balances} map;
 * other wallet events (e.g. WalletDebitRejected: nothing changed) are ignored.
 */
@Component
class WalletEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletEventsListener.class);
    private static final Set<String> HANDLED = Set.of(
            SourceEvents.WALLET_OPENED, SourceEvents.WALLET_CREDITED, SourceEvents.WALLET_DEBITED);

    /** Our reading of the v1 payloads we handle: only the player and the balances after the event. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WalletBalancesV1(String playerId, Map<String, Long> balances) {
    }

    private final ProjectWalletUseCase projectWallet;
    private final EnvelopeReader reader;

    WalletEventsListener(ProjectWalletUseCase projectWallet, EnvelopeReader reader) {
        this.projectWallet = projectWallet;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-wallet-events", topics = SourceEvents.WALLET_TOPIC)
    void onWalletEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        WalletBalancesV1 p = reader.payload(envelope, WalletBalancesV1.class);
        String type = envelope.eventType();
        WalletSection balances = new WalletSection(balance(type, p, "CASH"), balance(type, p, "CREDITS"),
                balance(type, p, "PRESTIGE"), balance(type, p, "RESEARCH_POINTS"));
        PlayerId playerId = PlayerId.of(p.playerId());

        var outcome = SourceEvents.WALLET_OPENED.equals(type)
                ? projectWallet.walletOpened(new WalletOpenedFact(envelope.eventId(), envelope.occurredAt(),
                        playerId, balances))
                : projectWallet.walletBalancesChanged(new WalletBalancesChangedFact(envelope.eventId(),
                        envelope.occurredAt(), playerId, balances));
        log.info("{} {} for player {}: {}", type, envelope.eventId(), envelope.aggregateId(), outcome);
    }

    private static long balance(String eventType, WalletBalancesV1 payload, String currency) {
        Long amount = payload.balances() == null ? null : payload.balances().get(currency);
        if (amount == null) {
            throw new UnprocessableEventException(eventType + " without a " + currency + " balance");
        }
        return amount;
    }
}
