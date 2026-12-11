package com.airlinemanager.wallet.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.wallet.application.port.in.CreditWalletCommand;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Credits and debits wallets on request. The only way money moves: there is no public endpoint.
 * Duplicates are dropped by message id (inbox) and by request id inside the use case. Insufficient
 * funds is answered with {@code WalletDebitRejected}, not an error. Errors: retried with backoff,
 * then dead-lettered; records that can never succeed (bad shape, unknown command or version,
 * invalid values, a reused request id) go to the DLT at once (see KafkaConsumerConfig).
 */
@Component
class WalletCommandsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletCommandsListener.class);

    private final CreditWalletUseCase creditWallet;
    private final DebitWalletUseCase debitWallet;
    private final ObjectMapper objectMapper;

    WalletCommandsListener(CreditWalletUseCase creditWallet, DebitWalletUseCase debitWallet,
                           ObjectMapper objectMapper) {
        this.creditWallet = creditWallet;
        this.debitWallet = debitWallet;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = WalletCommands.WALLET_COMMANDS_TOPIC)
    void onCommand(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = objectMapper.readValue(record.value(), EventEnvelope.class);
        String type = envelope.eventType();
        if (!WalletCommands.CREDIT_REQUESTED.equals(type) && !WalletCommands.DEBIT_REQUESTED.equals(type)) {
            // Our own topic: a command nobody handles is a bug of the sender, not something to skip.
            throw new UnprocessableEventException("Unknown wallet command " + type);
        }
        if (envelope.eventVersion() != 1) {
            throw new UnprocessableEventException("Unsupported " + type + " version " + envelope.eventVersion());
        }
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new UnprocessableEventException("Envelope without eventId or payload");
        }
        MoneyRequestV1 p = objectMapper.treeToValue(envelope.payload(), MoneyRequestV1.class);
        if (p.requestId() == null || p.playerId() == null || p.currency() == null || p.amount() == null
                || p.reason() == null) {
            throw new UnprocessableEventException(type + " needs requestId, playerId, currency, amount and reason");
        }
        RequestId requestId = RequestId.of(p.requestId());
        PlayerId playerId = PlayerId.of(p.playerId());
        Money amount = new Money(currency(p.currency()), p.amount());
        Reason reason = new Reason(p.reason());

        Object outcome = WalletCommands.CREDIT_REQUESTED.equals(type)
                ? creditWallet.credit(new CreditWalletCommand(envelope.eventId(), requestId, playerId, amount, reason))
                : debitWallet.debit(new DebitWalletCommand(envelope.eventId(), requestId, playerId, amount, reason));

        log.info("{} {} request {} for player {} ({} {} {}): {}", type, envelope.eventId(), requestId, playerId,
                amount.amount(), amount.currency(), reason, outcome);
    }

    private static Currency currency(String name) {
        try {
            return Currency.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new UnprocessableEventException("Unknown currency " + name);
        }
    }
}
