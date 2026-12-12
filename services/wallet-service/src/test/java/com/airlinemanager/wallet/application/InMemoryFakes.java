package com.airlinemanager.wallet.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.wallet.application.port.out.ProcessedEvents;
import com.airlinemanager.wallet.application.port.out.WalletMovementHistory;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.ReasonTotal;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.Wallet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory implementations of the output ports, for application tests without Spring. */
public final class InMemoryFakes {

    private InMemoryFakes() {
    }

    public static class InMemoryWalletRepository implements WalletRepository {
        public final Map<PlayerId, Wallet> wallets = new LinkedHashMap<>();
        public final List<String> locks = new ArrayList<>();

        @Override
        public Optional<Wallet> findById(PlayerId playerId) {
            return Optional.ofNullable(wallets.get(playerId));
        }

        @Override
        public Optional<Wallet> findByIdForUpdate(PlayerId playerId) {
            locks.add("update:" + playerId);
            return findById(playerId);
        }

        @Override
        public void lockForOpening(PlayerId playerId) {
            locks.add("open:" + playerId);
        }

        @Override
        public boolean exists(PlayerId playerId) {
            return wallets.containsKey(playerId);
        }

        @Override
        public Wallet save(Wallet wallet) {
            wallets.put(wallet.id(), wallet);
            return wallet;
        }
    }

    public static class InMemoryWalletRequestLog implements WalletRequestLog {
        public final Map<RequestId, WalletRequestEvent> answers = new LinkedHashMap<>();

        @Override
        public Optional<WalletRequestEvent> find(RequestId requestId) {
            return Optional.ofNullable(answers.get(requestId));
        }

        @Override
        public void record(WalletRequestEvent answer) {
            if (answers.putIfAbsent(answer.requestId(), answer) != null) {
                throw new IllegalStateException("Duplicate key: request " + answer.requestId() + " already recorded");
            }
        }
    }

    public static class InMemoryProcessedEvents implements ProcessedEvents {
        public final Set<UUID> processed = new HashSet<>();

        @Override
        public boolean markProcessed(UUID eventId) {
            return processed.add(eventId);
        }
    }

    public static class RecordingDomainEventPublisher implements DomainEventPublisher {
        public final List<DomainEvent> published = new ArrayList<>();

        @Override
        public void publish(List<? extends DomainEvent> events) {
            published.addAll(events);
        }
    }

    /**
     * The request log's read side in memory, one player's rows per {@link PlayerId}. The order is
     * {@code (occurredAt DESC, requestId DESC)} with Java's {@link UUID#compareTo}: Postgres orders
     * uuids differently, but each side is consistent with itself, which is all keyset paging needs.
     */
    public static class InMemoryWalletMovementHistory implements WalletMovementHistory {
        static final Comparator<WalletMovement> NEWEST_FIRST = Comparator
                .comparing(WalletMovement::occurredAt)
                .thenComparing(m -> m.requestId().value())
                .reversed();

        public final Map<PlayerId, List<WalletMovement>> rows = new LinkedHashMap<>();
        public final List<Integer> requestedMax = new ArrayList<>();
        public final List<CashFlowPeriod> requestedPeriods = new ArrayList<>();

        public void add(PlayerId playerId, WalletMovement movement) {
            rows.computeIfAbsent(playerId, p -> new ArrayList<>()).add(movement);
        }

        @Override
        public List<WalletMovement> page(PlayerId playerId, Currency currency, HistoryCursor before, int max) {
            requestedMax.add(max);
            return rows.getOrDefault(playerId, List.of()).stream()
                    .filter(m -> m.currency() == currency)
                    .filter(m -> before == null || NEWEST_FIRST.compare(m, cursorRow(before, m)) > 0)
                    .sorted(NEWEST_FIRST)
                    .limit(max)
                    .toList();
        }

        @Override
        public List<ReasonTotal> totals(PlayerId playerId, Currency currency, CashFlowPeriod period) {
            requestedPeriods.add(period);
            Map<String, long[]> sums = new LinkedHashMap<>();
            Map<String, WalletMovement> samples = new LinkedHashMap<>();
            for (WalletMovement m : rows.getOrDefault(playerId, List.of())) {
                if (m.currency() != currency || !m.outcome().movedMoney() || !period.contains(m.occurredAt())) {
                    continue;
                }
                String key = m.reason() + "|" + m.outcome();
                long[] sum = sums.computeIfAbsent(key, k -> new long[2]);
                sum[0] += m.requestedAmount();
                sum[1]++;
                samples.putIfAbsent(key, m);
            }
            List<ReasonTotal> totals = new ArrayList<>();
            sums.forEach((key, sum) -> totals.add(
                    new ReasonTotal(samples.get(key).reason(), samples.get(key).outcome(), sum[0], sum[1])));
            return totals;
        }

        /** A stand-in row at the cursor's position, to compare with the shared comparator. */
        private static WalletMovement cursorRow(HistoryCursor cursor, WalletMovement like) {
            return new WalletMovement(new RequestId(cursor.requestId()),
                    cursor.occurredAt(), like.outcome(), like.currency(), like.requestedAmount(), like.reason(),
                    like.balanceAfter(), like.rejectionCode());
        }
    }
}
