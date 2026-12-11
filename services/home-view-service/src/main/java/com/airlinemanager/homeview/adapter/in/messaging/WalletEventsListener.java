package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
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

/** Projects {@code wallet.wallet.events.v1} into the dashboard's wallet section. */
@Component
class WalletEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletEventsListener.class);
    private static final Set<String> HANDLED = Set.of(SourceEvents.WALLET_OPENED);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WalletOpenedV1(String playerId, Map<String, Long> balances) {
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
        WalletOpenedV1 p = reader.payload(envelope, WalletOpenedV1.class);
        WalletSection balances = new WalletSection(
                balance(p, "CASH"), balance(p, "CREDITS"), balance(p, "PRESTIGE"), balance(p, "RESEARCH_POINTS"));
        var outcome = projectWallet.walletOpened(new WalletOpenedFact(envelope.eventId(), envelope.occurredAt(),
                PlayerId.of(p.playerId()), balances));
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), envelope.aggregateId(), outcome);
    }

    private static long balance(WalletOpenedV1 payload, String currency) {
        Long amount = payload.balances() == null ? null : payload.balances().get(currency);
        if (amount == null) {
            throw new UnprocessableEventException("WalletOpened without a " + currency + " balance");
        }
        return amount;
    }
}
