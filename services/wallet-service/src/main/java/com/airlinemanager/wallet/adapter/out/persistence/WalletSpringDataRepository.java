package com.airlinemanager.wallet.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Add a {@code @Lock(PESSIMISTIC_WRITE) findByIdForUpdate} with the first use case that changes a wallet. */
interface WalletSpringDataRepository extends JpaRepository<WalletJpaEntity, UUID> {
}
