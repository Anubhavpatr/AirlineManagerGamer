package com.airlinemanager.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerCommand;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/** Starting balances come from the real application.yml (placeholder values in ADR 0003). */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + WalletServiceIntegrationTest.SECRET,
        "app.kafka.consumer.backoff-initial=100ms",
        "app.kafka.consumer.backoff-max=200ms",
        "outbox.relay.poll-interval=100ms"
})
class WalletServiceIntegrationTest {

    static final String SECRET = "integration-test-secret-integration-test-secret";
    static final String ISSUER = "airline-manager-auth";
    static final String PLAYER_TOPIC = "player.player.events.v1";
    static final String DLT = "player.player.events.v1.wallet-service.dlt";
    static final String WALLET_TOPIC = "wallet.wallet.events.v1";
    static final String COMMANDS_TOPIC = "wallet.wallet.commands.v1";
    static final String COMMANDS_DLT = "wallet.wallet.commands.v1.wallet-service.dlt";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&currentSchema=wallet");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired TestRestTemplate http;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OpenWalletForPlayerUseCase openWallet;
    @Autowired DebitWalletUseCase debitWallet;
    final ObjectMapper mapper = new ObjectMapper();

    // --- helpers -------------------------------------------------------------------------------

    static String token(String subject, String secret, String issuer) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer(issuer)
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    static String token(String subject) {
        return token(subject, SECRET, ISSUER);
    }

    ResponseEntity<JsonNode> getMe(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange("/api/wallets/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    static String playerEvent(UUID eventId, String eventType, int version, String playerId) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,
                 "aggregateType":"Player","aggregateId":"%s","occurredAt":"2026-12-11T04:14:51Z",
                 "producer":"player-service","futureField":"ignored",
                 "payload":{"playerId":"%s","displayName":"pilot1","avatarUrl":null,"rank":1}}
                """.formatted(eventId, eventType, version, playerId, playerId);
    }

    static String playerCreated(UUID eventId, String playerId) {
        return playerEvent(eventId, "player.PlayerCreated", 1, playerId);
    }

    void send(String topic, String key, String value) throws Exception {
        kafka.send(topic, key, value).get();
    }

    JsonNode awaitWallet(String playerId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> response = getMe(token(playerId));
            if (response.getStatusCode() == HttpStatus.OK) {
                return response.getBody();
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Wallet for " + playerId + " was not opened within 30 s");
    }

    List<ConsumerRecord<String, String>> readTopic(String topic, Duration wait,
                                                   Predicate<ConsumerRecord<String, String>> filter) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(topic));
            List<ConsumerRecord<String, String>> matches = new ArrayList<>();
            long deadline = System.currentTimeMillis() + wait.toMillis();
            while (System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                    if (filter.test(r)) {
                        matches.add(r);
                    }
                });
            }
            return matches;
        }
    }

    JsonNode json(String value) {
        try {
            return mapper.readTree(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String walletCommand(UUID eventId, String type, String playerId, String requestId, String currency,
                                long amount) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,
                 "aggregateType":"Wallet","aggregateId":"%s","occurredAt":"2026-12-11T04:14:51Z",
                 "producer":"network-service",
                 "payload":{"requestId":"%s","playerId":"%s","currency":"%s","amount":%d,"reason":"route.open"}}
                """.formatted(eventId, type, playerId, requestId, playerId, currency, amount);
    }

    PlayerId openWalletNow() {
        PlayerId player = new PlayerId(UUID.randomUUID());
        openWallet.openWallet(new OpenWalletForPlayerCommand(UUID.randomUUID(), player));
        return player;
    }

    long cashInDatabase(PlayerId player) {
        return tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT amount FROM wallet.wallet_balance WHERE player_id = CAST(:id AS uuid) AND currency = 'CASH'")
                .setParameter("id", player.toString()).getSingleResult()).longValue());
    }

    /** Runs every task on its own thread, all released at once, and returns their results. */
    static <T> List<T> inParallel(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    // --- tests ---------------------------------------------------------------------------------

    @Test
    void playerCreatedOpensExactlyOneWalletWithStartingBalances() throws Exception {
        String playerId = UUID.randomUUID().toString();
        UUID eventId = UUID.randomUUID();

        send(PLAYER_TOPIC, playerId, playerCreated(eventId, playerId));
        send(PLAYER_TOPIC, playerId, playerCreated(eventId, playerId));                    // duplicate delivery
        send(PLAYER_TOPIC, playerId, playerCreated(UUID.randomUUID(), playerId));          // new id, same player
        send(PLAYER_TOPIC, playerId, playerEvent(UUID.randomUUID(), "player.PlayerProfileUpdated", 1, playerId));

        JsonNode wallet = awaitWallet(playerId);
        assertThat(wallet.get("playerId").asText()).isEqualTo(playerId);
        assertThat(wallet.get("cash").asLong()).isEqualTo(5_000_000);
        assertThat(wallet.get("credits").asLong()).isEqualTo(100);
        assertThat(wallet.get("prestige").asLong()).isZero();
        assertThat(wallet.get("researchPoints").asLong()).isZero();

        List<ConsumerRecord<String, String>> opened = readTopic(WALLET_TOPIC, Duration.ofSeconds(6),
                r -> playerId.equals(r.key()));
        assertThat(opened).hasSize(1);
        JsonNode envelope = json(opened.get(0).value());
        assertThat(envelope.get("eventType").asText()).isEqualTo("wallet.WalletOpened");
        assertThat(envelope.get("producer").asText()).isEqualTo("wallet-service");
        assertThat(envelope.at("/payload/playerId").asText()).isEqualTo(playerId);
        assertThat(envelope.at("/payload/balances/CASH").asLong()).isEqualTo(5_000_000);
        assertThat(envelope.at("/payload/balances/CREDITS").asLong()).isEqualTo(100);
        assertThat(envelope.at("/payload/balances").size()).isEqualTo(4);

        Long inboxRows = tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM wallet.processed_event WHERE event_id = CAST(:id AS uuid)")
                .setParameter("id", eventId.toString()).getSingleResult()).longValue());
        assertThat(inboxRows).isEqualTo(1);
        Long balanceRows = tx.execute(s -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM wallet.wallet_balance WHERE player_id = CAST(:id AS uuid)")
                .setParameter("id", playerId).getSingleResult()).longValue());
        assertThat(balanceRows).isEqualTo(4);
    }

    @Test
    void everythingLivesInTheWalletSchemaNotPublic() {
        Object publicInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('public.processed_event') AS text)").getSingleResult());
        Object walletInbox = tx.execute(s -> entityManager
                .createNativeQuery("SELECT CAST(to_regclass('wallet.processed_event') AS text)").getSingleResult());
        assertThat(publicInbox).isNull();
        assertThat(walletInbox).isNotNull();
    }

    @Test
    void unprocessableRecordsGoToTheDeadLetterTopic() throws Exception {
        String badJsonKey = "bad-" + UUID.randomUUID();
        String v2Key = "v2-" + UUID.randomUUID();
        String badIdKey = "bad-id-" + UUID.randomUUID();

        send(PLAYER_TOPIC, badJsonKey, "this is not json");
        send(PLAYER_TOPIC, v2Key, playerEvent(UUID.randomUUID(), "player.PlayerCreated", 2, UUID.randomUUID().toString()));
        send(PLAYER_TOPIC, badIdKey, playerCreated(UUID.randomUUID(), "not-a-uuid"));

        List<ConsumerRecord<String, String>> dead = readTopic(DLT, Duration.ofSeconds(10),
                r -> List.of(badJsonKey, v2Key, badIdKey).contains(r.key()));
        assertThat(dead).extracting(ConsumerRecord::key).containsExactlyInAnyOrder(badJsonKey, v2Key, badIdKey);

        String playerId = UUID.randomUUID().toString();
        send(PLAYER_TOPIC, playerId, playerCreated(UUID.randomUUID(), playerId));
        assertThat(awaitWallet(playerId).get("cash").asLong()).isEqualTo(5_000_000);
    }

    @Test
    void tokensWithAWrongKeyOrIssuerAreRejected() {
        String playerId = UUID.randomUUID().toString();

        assertThat(getMe(token(playerId, "some-other-secret-some-other-secret-1234", ISSUER)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(playerId, SECRET, "someone-else")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getMe(token(playerId)).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void twoParallelDebitsCannotOverdraw() throws Exception {
        PlayerId player = openWalletNow(); // 5,000,000 cash
        Money threeMillion = new Money(Currency.CASH, 3_000_000);
        Callable<DebitWalletUseCase.Outcome> debit = () -> debitWallet.debit(new DebitWalletCommand(UUID.randomUUID(),
                new RequestId(UUID.randomUUID()), player, threeMillion, new Reason("route.open")));

        List<DebitWalletUseCase.Outcome> outcomes = inParallel(List.of(debit, debit));

        assertThat(outcomes).containsExactlyInAnyOrder(DebitWalletUseCase.Outcome.DEBITED,
                DebitWalletUseCase.Outcome.REJECTED);
        assertThat(cashInDatabase(player)).isEqualTo(2_000_000);
    }

    @Test
    void manyParallelDebitsTakeExactlyWhatIsThere() throws Exception {
        PlayerId player = openWalletNow();
        Money oneMillion = new Money(Currency.CASH, 1_000_000);
        List<Callable<DebitWalletUseCase.Outcome>> debits = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            debits.add(() -> debitWallet.debit(new DebitWalletCommand(UUID.randomUUID(),
                    new RequestId(UUID.randomUUID()), player, oneMillion, new Reason("route.open"))));
        }

        List<DebitWalletUseCase.Outcome> outcomes = inParallel(debits);

        assertThat(outcomes).filteredOn(o -> o == DebitWalletUseCase.Outcome.DEBITED).hasSize(5);
        assertThat(outcomes).filteredOn(o -> o == DebitWalletUseCase.Outcome.REJECTED).hasSize(7);
        assertThat(cashInDatabase(player)).isZero();
    }

    @Test
    void theSameRequestSentInParallelDebitsOnce() throws Exception {
        PlayerId player = openWalletNow();
        RequestId request = new RequestId(UUID.randomUUID());
        Callable<DebitWalletUseCase.Outcome> debit = () -> debitWallet.debit(new DebitWalletCommand(UUID.randomUUID(),
                request, player, new Money(Currency.CASH, 1_000_000), new Reason("route.open")));

        List<DebitWalletUseCase.Outcome> outcomes = inParallel(List.of(debit, debit, debit, debit));

        assertThat(outcomes).filteredOn(o -> o == DebitWalletUseCase.Outcome.DEBITED).hasSize(1);
        assertThat(outcomes).filteredOn(o -> o == DebitWalletUseCase.Outcome.REPEATED_REQUEST).hasSize(3);
        assertThat(cashInDatabase(player)).isEqualTo(4_000_000);
    }

    @Test
    void commandsAreAnsweredOnTheEventsTopicInOrder() throws Exception {
        String playerId = UUID.randomUUID().toString();
        send(PLAYER_TOPIC, playerId, playerCreated(UUID.randomUUID(), playerId));
        awaitWallet(playerId);
        String debitA = UUID.randomUUID().toString();
        String debitB = UUID.randomUUID().toString();
        String creditC = UUID.randomUUID().toString();
        UUID firstMessage = UUID.randomUUID();

        send(COMMANDS_TOPIC, playerId, walletCommand(firstMessage, "wallet.DebitRequested", playerId, debitA, "CASH", 1_000_000));
        send(COMMANDS_TOPIC, playerId, walletCommand(firstMessage, "wallet.DebitRequested", playerId, debitA, "CASH", 1_000_000)); // redelivery
        send(COMMANDS_TOPIC, playerId, walletCommand(UUID.randomUUID(), "wallet.DebitRequested", playerId, debitA, "CASH", 1_000_000)); // asker retries
        send(COMMANDS_TOPIC, playerId, walletCommand(UUID.randomUUID(), "wallet.DebitRequested", playerId, debitB, "CASH", 10_000_000));
        send(COMMANDS_TOPIC, playerId, walletCommand(UUID.randomUUID(), "wallet.CreditRequested", playerId, creditC, "CREDITS", 5));

        List<JsonNode> events = readTopic(WALLET_TOPIC, Duration.ofSeconds(8), r -> playerId.equals(r.key()))
                .stream().map(r -> json(r.value())).toList();

        assertThat(events).extracting(e -> e.get("eventType").asText()).containsExactly(
                "wallet.WalletOpened", "wallet.WalletDebited", "wallet.WalletDebited",
                "wallet.WalletDebitRejected", "wallet.WalletCredited");
        JsonNode debited = events.get(1);
        assertThat(debited.at("/payload/requestId").asText()).isEqualTo(debitA);
        assertThat(debited.at("/payload/amount").asLong()).isEqualTo(1_000_000);
        assertThat(debited.at("/payload/reason").asText()).isEqualTo("route.open");
        assertThat(debited.at("/payload/balances/CASH").asLong()).isEqualTo(4_000_000);
        JsonNode repeated = events.get(2);
        assertThat(repeated.get("eventId").asText()).isNotEqualTo(debited.get("eventId").asText());
        assertThat(repeated.get("payload")).isEqualTo(debited.get("payload"));
        assertThat(repeated.get("occurredAt")).isEqualTo(debited.get("occurredAt"));
        JsonNode rejected = events.get(3);
        assertThat(rejected.at("/payload/requestId").asText()).isEqualTo(debitB);
        assertThat(rejected.at("/payload/rejectionCode").asText()).isEqualTo("wallet.insufficient_funds");
        assertThat(rejected.at("/payload/balances/CASH").asLong()).isEqualTo(4_000_000);
        JsonNode credited = events.get(4);
        assertThat(credited.at("/payload/requestId").asText()).isEqualTo(creditC);
        assertThat(credited.at("/payload/balances/CREDITS").asLong()).isEqualTo(105);

        JsonNode wallet = getMe(token(playerId)).getBody();
        assertThat(wallet.get("cash").asLong()).isEqualTo(4_000_000);
        assertThat(wallet.get("credits").asLong()).isEqualTo(105);
        Long requestRows = tx.execute(st -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM wallet.wallet_request WHERE player_id = CAST(:id AS uuid)")
                .setParameter("id", playerId).getSingleResult()).longValue());
        assertThat(requestRows).isEqualTo(3);
    }

    @Test
    void unprocessableCommandsGoToTheirDeadLetterTopic() throws Exception {
        PlayerId player = openWalletNow();
        String playerId = player.toString();
        String reused = UUID.randomUUID().toString();
        String badJsonKey = "bad-" + UUID.randomUUID();
        String unknownKey = "unknown-" + UUID.randomUUID();
        String noWalletKey = UUID.randomUUID().toString();

        send(COMMANDS_TOPIC, playerId, walletCommand(UUID.randomUUID(), "wallet.DebitRequested", playerId, reused, "CASH", 1));
        send(COMMANDS_TOPIC, playerId, walletCommand(UUID.randomUUID(), "wallet.DebitRequested", playerId, reused, "CASH", 2));
        send(COMMANDS_TOPIC, badJsonKey, "this is not json");
        send(COMMANDS_TOPIC, unknownKey, walletCommand(UUID.randomUUID(), "wallet.MoneyPrinted", playerId,
                UUID.randomUUID().toString(), "CASH", 1));
        send(COMMANDS_TOPIC, noWalletKey, walletCommand(UUID.randomUUID(), "wallet.DebitRequested", noWalletKey,
                UUID.randomUUID().toString(), "CASH", 1)); // retried, then dead-lettered

        List<ConsumerRecord<String, String>> dead = readTopic(COMMANDS_DLT, Duration.ofSeconds(12),
                r -> List.of(playerId, badJsonKey, unknownKey, noWalletKey).contains(r.key()));
        assertThat(dead).extracting(ConsumerRecord::key)
                .containsExactlyInAnyOrder(playerId, badJsonKey, unknownKey, noWalletKey);
        assertThat(json(dead.stream().filter(r -> playerId.equals(r.key())).findFirst().orElseThrow().value())
                .at("/payload/amount").asLong()).isEqualTo(2);
        assertThat(cashInDatabase(player)).isEqualTo(4_999_999);
    }
}
