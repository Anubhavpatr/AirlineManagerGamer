package com.airlinemanager.research.adapter.in.messaging;

import com.airlinemanager.research.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.research.application.port.in.GameWorldStartedFact;
import com.airlinemanager.research.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.research.application.port.in.OpenResearchProfileUseCase;
import com.airlinemanager.research.application.port.in.PlayerCreatedFact;
import com.airlinemanager.research.application.port.in.WalletAnswerCommand;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The three listeners without Kafka or Spring: the producers' real payloads, unknown fields, bad shapes (DLT). */
class ListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> calls = new ArrayList<>();

    final PlayerEventsListener players = new PlayerEventsListener(f -> {
        calls.add(f);
        return OpenResearchProfileUseCase.Outcome.OPENED;
    }, reader);
    final WalletEventsListener wallet = new WalletEventsListener(c -> {
        calls.add(c);
        return HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST;
    }, reader);
    final WorldEventsListener world = new WorldEventsListener(f -> {
        calls.add(f);
        return CacheGameClockUseCase.Outcome.APPLIED;
    }, reader);

    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    final String request = UUID.randomUUID().toString();

    String envelope(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-14T04:14:51Z","producer":"test","futureField":1,"payload":%s}
                """.formatted(eventId, type, version, player, payload);
    }

    static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", value);
    }

    @Test
    void playerCreatedOpensTheProfile() throws Exception {
        players.onPlayerEvent(record(envelope("player.PlayerCreated", 1, """
                {"playerId":"%s","userAccountId":"%s","displayName":"Ada","extra":true}""".formatted(player,
                UUID.randomUUID()))));
        assertThat(calls).singleElement().isInstanceOfSatisfying(PlayerCreatedFact.class, f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.playerId().toString()).isEqualTo(player);
        });
    }

    @Test
    void otherPlayerEventsAreIgnored() throws Exception {
        players.onPlayerEvent(record(envelope("player.PlayerProfileUpdated", 1, "{}")));
        assertThat(calls).isEmpty();
    }

    @Test
    void aPlayerCreatedWithoutPlayerIdOrInANewVersionGoesToTheDlt() {
        assertThatThrownBy(() -> players.onPlayerEvent(record(envelope("player.PlayerCreated", 1, "{}"))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> players.onPlayerEvent(record(envelope("player.PlayerCreated", 2,
                "{\"playerId\":\"%s\"}".formatted(player))))).isInstanceOf(UnprocessableEventException.class);
        assertThat(calls).isEmpty();
    }

    @Test
    void walletAnswersAreMatchedByRequestId() throws Exception {
        String balances = "\"balances\":{\"CASH\":1,\"CREDITS\":0,\"PRESTIGE\":0,\"RESEARCH_POINTS\":5}";
        wallet.onWalletEvent(record(envelope("wallet.WalletDebited", 1, """
                {"playerId":"%s","requestId":"%s","currency":"RESEARCH_POINTS","amount":500000,"reason":"research.purchase",%s}"""
                .formatted(player, request, balances))));
        wallet.onWalletEvent(record(envelope("wallet.WalletDebitRejected", 1, """
                {"playerId":"%s","requestId":"%s","currency":"RESEARCH_POINTS","amount":500000,"reason":"research.purchase",
                 "rejectionCode":"wallet.insufficient_funds",%s}""".formatted(player, request, balances))));
        wallet.onWalletEvent(record(envelope("wallet.WalletCredited", 1, """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":1,"reason":"lab.convert",%s}"""
                .formatted(player, request, balances))));
        assertThat(calls).extracting(c -> ((WalletAnswerCommand) c).kind()).containsExactly(
                WalletAnswerCommand.Kind.DEBITED, WalletAnswerCommand.Kind.DEBIT_REJECTED,
                WalletAnswerCommand.Kind.CREDITED);
        assertThat(((WalletAnswerCommand) calls.get(1)).rejectionCode()).isEqualTo("wallet.insufficient_funds");
        assertThat(((WalletAnswerCommand) calls.get(0)).requestId().toString()).isEqualTo(request);
    }

    @Test
    void otherWalletEventsAreIgnoredAndARejectionNeedsItsCode() throws Exception {
        wallet.onWalletEvent(record(envelope("wallet.WalletOpened", 1, "{}")));
        assertThat(calls).isEmpty();
        assertThatThrownBy(() -> wallet.onWalletEvent(record(envelope("wallet.WalletDebitRejected", 1, """
                {"playerId":"%s","requestId":"%s"}""".formatted(player, request)))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void gameWorldStartedIsCached() throws Exception {
        world.onWorldEvent(record(envelope("world.GameWorldStarted", 1, """
                {"worldId":"w","gameEpoch":"2031-01-01T00:00:00Z","startedAt":"2026-12-14T00:00:00Z","speed":24}""")));
        assertThat(calls).singleElement().isInstanceOfSatisfying(GameWorldStartedFact.class, f -> {
            assertThat(f.gameEpoch()).isEqualTo(Instant.parse("2031-01-01T00:00:00Z"));
            assertThat(f.speed()).isEqualTo(24);
        });
    }

    @Test
    void aMalformedClockGoesToTheDlt() {
        assertThatThrownBy(() -> world.onWorldEvent(record(envelope("world.GameWorldStarted", 1, """
                {"worldId":"w","gameEpoch":"yesterday","startedAt":"2026-12-14T00:00:00Z","speed":24}"""))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> world.onWorldEvent(record(envelope("world.GameWorldStarted", 1, """
                {"worldId":"w","gameEpoch":"2031-01-01T00:00:00Z","startedAt":"2026-12-14T00:00:00Z","speed":0}"""))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThat(calls).isEmpty();
    }
}
