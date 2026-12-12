package com.airlinemanager.wallet.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Wallet;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Repository
class WalletPersistenceAdapter implements WalletRepository {

    static final String OPEN_LOCK_NAMESPACE = "wallet.open";

    private final WalletSpringDataRepository repository;
    private final EntityManager entityManager;

    WalletPersistenceAdapter(WalletSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Wallet> findById(PlayerId playerId) {
        return repository.findById(playerId.value()).map(WalletPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Wallet> findByIdForUpdate(PlayerId playerId) {
        return repository.findByIdForUpdate(playerId.value()).map(WalletPersistenceAdapter::toDomain);
    }

    @Override
    public void lockForOpening(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(OPEN_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public boolean exists(PlayerId playerId) {
        return repository.existsById(playerId.value());
    }

    /**
     * Updates the managed row when the wallet was loaded in this transaction (findByIdForUpdate put
     * it in the persistence context, so no extra query); otherwise inserts a new row.
     */
    @Override
    public Wallet save(Wallet wallet) {
        WalletJpaEntity entity = repository.findById(wallet.id().value())
                .orElseGet(() -> WalletJpaEntity.newRow(wallet.id().value(), wallet.openedAt()));
        Map<String, Long> balances = new HashMap<>();
        wallet.balances().forEach((currency, money) -> balances.put(currency.name(), money.amount()));
        entity.apply(balances, wallet.updatedAt());
        return toDomain(repository.saveAndFlush(entity));
    }

    private static Wallet toDomain(WalletJpaEntity e) {
        Map<Currency, Money> balances = new EnumMap<>(Currency.class);
        e.getBalances().forEach((currency, amount) -> {
            Currency c = Currency.valueOf(currency);
            balances.put(c, new Money(c, amount));
        });
        return Wallet.restore(new PlayerId(e.getId()), balances, e.getOpenedAt(), e.getUpdatedAt());
    }
}
