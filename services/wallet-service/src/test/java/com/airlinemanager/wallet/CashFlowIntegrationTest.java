package com.airlinemanager.wallet;

import com.airlinemanager.wallet.application.port.in.CreditWalletCommand;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerCommand;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The cash-flow endpoints against the real {@code wallet_request} table (ADR 0025): keyset pages
 * over 1,000 rows with many equal {@code occurred_at} values, the summary against the items, and a
 * rejected debit from the real debit use case.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + WalletServiceIntegrationTest.SECRET,
        "outbox.relay.poll-interval=100ms"
})
class CashFlowIntegrationTest {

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

    /** 1,000 CASH rows in 20 groups of 50 with the same time, every outcome and category. */
    static final String BULK_CASH_ROWS = """
            INSERT INTO wallet.wallet_request (request_id, event_id, player_id, outcome, currency, amount, reason,
                                               balances, rejection_code, occurred_at)
            SELECT gen_random_uuid(), gen_random_uuid(), CAST(:player AS uuid),
                   CASE WHEN g % 10 = 0 THEN 'DEBIT_REJECTED' WHEN g % 3 = 0 THEN 'DEBITED' ELSE 'CREDITED' END,
                   :currency, 100 + g,
                   (ARRAY['flight.revenue', 'flight.loss', 'aircraft.purchase', 'aircraft.check_a', 'route.open',
                          'route.audit', 'hub.refund', 'mystery.thing'])[1 + g % 8],
                   jsonb_build_object('CASH', 1000000 + g, 'CREDITS', 100, 'PRESTIGE', 0, 'RESEARCH_POINTS', 0),
                   CASE WHEN g % 10 = 0 THEN 'wallet.insufficient_funds' END,
                   TIMESTAMPTZ '2026-12-10T00:00:00Z' + (g / 50) * INTERVAL '1 minute'
            FROM generate_series(0, :rows - 1) g""";

    @Autowired TestRestTemplate http;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired OpenWalletForPlayerUseCase openWallet;
    @Autowired DebitWalletUseCase debitWallet;
    @Autowired CreditWalletUseCase creditWallet;

    // --- helpers -------------------------------------------------------------------------------

    PlayerId openWalletNow() {
        PlayerId player = new PlayerId(UUID.randomUUID());
        openWallet.openWallet(new OpenWalletForPlayerCommand(UUID.randomUUID(), player));
        return player;
    }

    void insertRows(PlayerId player, String currency, int rows) {
        tx.executeWithoutResult(s -> entityManager.createNativeQuery(BULK_CASH_ROWS)
                .setParameter("player", player.toString())
                .setParameter("currency", currency)
                .setParameter("rows", rows)
                .executeUpdate());
    }

    @SuppressWarnings("unchecked")
    List<String> requestIdsInDatabaseOrder(PlayerId player) {
        return tx.execute(s -> ((List<Object>) entityManager.createNativeQuery("""
                        SELECT CAST(request_id AS text) FROM wallet.wallet_request
                        WHERE player_id = CAST(:player AS uuid) AND currency = 'CASH'
                        ORDER BY occurred_at DESC, request_id DESC""")
                .setParameter("player", player.toString()).getResultList()).stream().map(Object::toString).toList());
    }

    ResponseEntity<JsonNode> get(PlayerId player, String path, Map<String, String> params) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath(path);
        params.forEach(uri::queryParam);
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(WalletServiceIntegrationTest.token(player.toString()));
        return http.exchange(uri.encode().build().toUriString(), HttpMethod.GET, new HttpEntity<>(headers),
                JsonNode.class);
    }

    List<JsonNode> allPages(PlayerId player, int limit) {
        List<JsonNode> items = new ArrayList<>();
        String before = null;
        int pages = 0;
        do {
            Map<String, String> params = new HashMap<>(Map.of("limit", String.valueOf(limit)));
            if (before != null) {
                params.put("before", before);
            }
            ResponseEntity<JsonNode> page = get(player, "/api/wallets/me/transactions", params);
            assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
            page.getBody().get("items").forEach(items::add);
            JsonNode next = page.getBody().get("nextCursor");
            before = next.isNull() ? null : next.asText();
            assertThat(++pages).as("pages").isLessThan(1_000);
        } while (before != null);
        return items;
    }

    // --- tests ---------------------------------------------------------------------------------

    @Test
    void pagesOverAThousandRowsWithEqualTimesLoseAndRepeatNothing() {
        PlayerId player = openWalletNow();
        PlayerId someoneElse = openWalletNow();
        insertRows(player, "CASH", 1_000);
        insertRows(player, "CREDITS", 50);            // another currency: not in the CASH history
        insertRows(someoneElse, "CASH", 200);         // same times, another player: never seen

        List<JsonNode> items = allPages(player, 37);

        List<String> ids = items.stream().map(i -> i.get("requestId").asText()).toList();
        assertThat(ids).hasSize(1_000);
        assertThat(new HashSet<>(ids)).hasSize(1_000);
        assertThat(ids).containsExactlyElementsOf(requestIdsInDatabaseOrder(player));
        for (int i = 1; i < items.size(); i++) {
            assertThat(Instant.parse(items.get(i).get("occurredAt").asText()))
                    .isBeforeOrEqualTo(Instant.parse(items.get(i - 1).get("occurredAt").asText()));
        }
        assertThat(items).allSatisfy(i -> {
            long requested = i.get("requestedAmount").asLong();
            switch (i.get("outcome").asText()) {
                case "CREDITED" -> assertThat(i.get("amount").asLong()).isEqualTo(requested);
                case "DEBITED" -> assertThat(i.get("amount").asLong()).isEqualTo(-requested);
                default -> {
                    assertThat(i.get("amount").asLong()).isZero();
                    assertThat(i.get("rejectionCode").asText()).isEqualTo("wallet.insufficient_funds");
                }
            }
        });
        assertThat(allPages(player, 100)).hasSize(1_000);
    }

    @Test
    void theSummaryEqualsTheSumOfTheItems() {
        PlayerId player = openWalletNow();
        insertRows(player, "CASH", 1_000);
        List<JsonNode> items = allPages(player, 100);
        Instant from = Instant.parse("2026-12-10T00:05:00Z");
        Instant to = Instant.parse("2026-12-10T00:15:00Z");

        JsonNode summary = get(player, "/api/wallets/me/summary",
                Map.of("from", from.toString(), "to", to.toString())).getBody();

        long income = 0;
        long expenses = 0;
        Map<String, long[]> byCategory = new HashMap<>();
        for (JsonNode item : items) {
            Instant at = Instant.parse(item.get("occurredAt").asText());
            if (at.isBefore(from) || !at.isBefore(to) || "DEBIT_REJECTED".equals(item.get("outcome").asText())) {
                continue;
            }
            long amount = item.get("amount").asLong();
            long[] c = byCategory.computeIfAbsent(item.get("category").asText(), k -> new long[3]);
            if (amount > 0) {
                income += amount;
                c[0] += amount;
            } else {
                expenses -= amount;
                c[1] -= amount;
            }
            c[2]++;
        }
        assertThat(income).isPositive();
        assertThat(expenses).isPositive();
        assertThat(summary.get("income").asLong()).isEqualTo(income);
        assertThat(summary.get("expenses").asLong()).isEqualTo(expenses);
        assertThat(summary.get("net").asLong()).isEqualTo(income - expenses);
        assertThat(summary.get("byCategory")).hasSize(11); // seven, plus loans and research (round 8), staff (round 10), cargo (round 13)
        summary.get("byCategory").forEach(c -> {
            long[] expected = byCategory.getOrDefault(c.get("category").asText(), new long[3]);
            assertThat(c.get("income").asLong()).as(c.toString()).isEqualTo(expected[0]);
            assertThat(c.get("expenses").asLong()).as(c.toString()).isEqualTo(expected[1]);
            assertThat(c.get("count").asLong()).as(c.toString()).isEqualTo(expected[2]);
        });
    }

    @Test
    void aRejectedDebitIsShownWithItsCodeAndChangesNoBalance() {
        PlayerId player = openWalletNow(); // 5,000,000 cash
        RequestId debit = new RequestId(UUID.randomUUID());
        RequestId rejected = new RequestId(UUID.randomUUID());
        RequestId credit = new RequestId(UUID.randomUUID());
        Money threeMillion = new Money(Currency.CASH, 3_000_000);

        assertThat(debitWallet.debit(new DebitWalletCommand(UUID.randomUUID(), debit, player, threeMillion,
                new Reason("route.open")))).isEqualTo(DebitWalletUseCase.Outcome.DEBITED);
        assertThat(debitWallet.debit(new DebitWalletCommand(UUID.randomUUID(), rejected, player, threeMillion,
                new Reason("hub.purchase")))).isEqualTo(DebitWalletUseCase.Outcome.REJECTED);
        assertThat(creditWallet.credit(new CreditWalletCommand(UUID.randomUUID(), credit, player,
                new Money(Currency.CASH, 100), new Reason("flight.revenue")))).isEqualTo(CreditWalletUseCase.Outcome.CREDITED);

        Map<String, JsonNode> byRequest = new HashMap<>();
        allPages(player, 50).forEach(i -> byRequest.put(i.get("requestId").asText(), i));

        assertThat(byRequest).hasSize(3);
        JsonNode d = byRequest.get(debit.value().toString());
        assertThat(d.get("amount").asLong()).isEqualTo(-3_000_000);
        assertThat(d.get("balanceAfter").asLong()).isEqualTo(2_000_000);
        assertThat(d.get("category").asText()).isEqualTo("network");
        JsonNode r = byRequest.get(rejected.value().toString());
        assertThat(r.get("outcome").asText()).isEqualTo("DEBIT_REJECTED");
        assertThat(r.get("amount").asLong()).isZero();
        assertThat(r.get("requestedAmount").asLong()).isEqualTo(3_000_000);
        assertThat(r.get("balanceAfter").asLong()).isEqualTo(2_000_000);
        assertThat(r.get("rejectionCode").asText()).isEqualTo("wallet.insufficient_funds");
        JsonNode c = byRequest.get(credit.value().toString());
        assertThat(c.get("amount").asLong()).isEqualTo(100);
        assertThat(c.get("balanceAfter").asLong()).isEqualTo(2_000_100);
        assertThat(c.get("category").asText()).isEqualTo("flights");

        JsonNode summary = get(player, "/api/wallets/me/summary", Map.of()).getBody();
        assertThat(summary.get("income").asLong()).isEqualTo(100);
        assertThat(summary.get("expenses").asLong()).isEqualTo(3_000_000);
        assertThat(summary.get("net").asLong()).isEqualTo(-2_999_900);
        JsonNode network = summary.get("byCategory").get(3);
        assertThat(network.get("category").asText()).isEqualTo("network");
        assertThat(network.get("count").asLong()).isEqualTo(1);
    }

    /** Round 8 (brief section C.3, ADR 0028): loan and research reasons land in their own categories. */
    @Test
    void loanAndResearchMovementsHaveTheirOwnCategories() {
        PlayerId player = openWalletNow();
        credit(player, Currency.CASH, 1_000_000, "loan.disbursement");
        debit(player, Currency.CASH, 100_000, "loan.installment");
        debit(player, Currency.CASH, 50_000, "loan.repayment");
        credit(player, Currency.CASH, 70_000, "lab.convert");
        credit(player, Currency.RESEARCH_POINTS, 200_000, "research.budget");
        debit(player, Currency.RESEARCH_POINTS, 150_000, "research.purchase");
        credit(player, Currency.RESEARCH_POINTS, 150_000, "research.refund");

        Map<String, String> cash = new HashMap<>();
        allPages(player, 50).forEach(i -> cash.put(i.get("reason").asText(), i.get("category").asText()));
        assertThat(cash).containsEntry("loan.disbursement", "loans").containsEntry("loan.installment", "loans")
                .containsEntry("loan.repayment", "loans").containsEntry("lab.convert", "research");

        JsonNode summary = get(player, "/api/wallets/me/summary", Map.of()).getBody();
        Map<String, JsonNode> byCategory = new HashMap<>();
        summary.get("byCategory").forEach(c -> byCategory.put(c.get("category").asText(), c));
        assertThat(byCategory.get("loans").get("income").asLong()).isEqualTo(1_000_000);
        assertThat(byCategory.get("loans").get("expenses").asLong()).isEqualTo(150_000);
        assertThat(byCategory.get("loans").get("count").asLong()).isEqualTo(3);
        assertThat(byCategory.get("research").get("income").asLong()).isEqualTo(70_000);
        assertThat(byCategory.get("refunds").get("count").asLong()).isZero();

        JsonNode rp = get(player, "/api/wallets/me/summary", Map.of("currency", "RESEARCH_POINTS")).getBody();
        rp.get("byCategory").forEach(c -> {
            if ("research".equals(c.get("category").asText())) {
                assertThat(c.get("count").asLong()).isEqualTo(3);
                assertThat(c.get("income").asLong()).isEqualTo(350_000);
                assertThat(c.get("expenses").asLong()).isEqualTo(150_000);
            } else {
                assertThat(c.get("count").asLong()).as(c.toString()).isZero();
            }
        });
    }

    private void credit(PlayerId player, Currency currency, long amount, String reason) {
        assertThat(creditWallet.credit(new CreditWalletCommand(UUID.randomUUID(), new RequestId(UUID.randomUUID()),
                player, new Money(currency, amount), new Reason(reason)))).isEqualTo(CreditWalletUseCase.Outcome.CREDITED);
    }

    private void debit(PlayerId player, Currency currency, long amount, String reason) {
        assertThat(debitWallet.debit(new DebitWalletCommand(UUID.randomUUID(), new RequestId(UUID.randomUUID()),
                player, new Money(currency, amount), new Reason(reason)))).isEqualTo(DebitWalletUseCase.Outcome.DEBITED);
    }

    @Test
    void aPlayerWithoutAWalletHasAnEmptyHistory() {
        PlayerId nobody = new PlayerId(UUID.randomUUID());

        ResponseEntity<JsonNode> page = get(nobody, "/api/wallets/me/transactions", Map.of());

        assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page.getBody().get("items")).isEmpty();
        assertThat(page.getBody().get("nextCursor").isNull()).isTrue();
    }

    @Test
    void theKeysetIndexExists() {
        Object index = tx.execute(s -> entityManager.createNativeQuery(
                "SELECT CAST(to_regclass('wallet.ix_wallet_request_history') AS text)").getSingleResult());
        assertThat(index).isNotNull();
    }

    @Test
    void badParametersAre400WithTheirCodes() {
        PlayerId player = openWalletNow();
        assertThat(get(player, "/api/wallets/me/transactions", Map.of("limit", "500")).getBody()
                .get("code").asText()).isEqualTo("wallet.invalid_limit");
        assertThat(get(player, "/api/wallets/me/transactions", Map.of("before", "nope")).getBody()
                .get("code").asText()).isEqualTo("wallet.invalid_cursor");
        assertThat(get(player, "/api/wallets/me/summary",
                Map.of("from", "2026-10-01T00:00:00Z", "to", "2026-12-01T00:00:00Z")).getBody()
                .get("code").asText()).isEqualTo("wallet.range_too_large");
    }
}
