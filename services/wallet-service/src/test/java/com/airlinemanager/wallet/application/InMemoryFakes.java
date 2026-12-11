package com.airlinemanager.wallet.application;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.wallet.application.port.out.ProcessedEvents;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.Wallet;

import java.util.ArrayList;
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
}
