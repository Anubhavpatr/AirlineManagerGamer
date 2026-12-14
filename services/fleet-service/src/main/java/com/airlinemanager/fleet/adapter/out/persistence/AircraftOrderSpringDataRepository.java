package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface AircraftOrderSpringDataRepository extends JpaRepository<AircraftOrderJpaEntity, UUID> {

    /** {@code SELECT … FOR UPDATE SKIP LOCKED}: empty if another transaction holds the row (ADR 0019). */
    @Query(value = "SELECT * FROM aircraft_order WHERE order_id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<AircraftOrderJpaEntity> findByIdForUpdateSkipLocked(@Param("id") UUID id);

    /** {@code SELECT … FOR UPDATE} by the debit's request id (ADR 0001). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM AircraftOrderJpaEntity o WHERE o.requestId = :requestId")
    Optional<AircraftOrderJpaEntity> findByRequestIdForUpdate(@Param("requestId") UUID requestId);

    /**
     * The fulfilment claim (ADR 0039): {@code PAID} orders after {@code after}, keyset by order id,
     * {@code FOR UPDATE SKIP LOCKED} (index {@code ix_aircraft_order_paid}).
     */
    @Query(value = "SELECT order_id FROM aircraft_order WHERE status = 'PAID' AND order_id > :after"
            + " ORDER BY order_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<UUID> claimPaidSkipLocked(@Param("after") UUID after, @Param("limit") int limit);

    /**
     * The payment-timeout claim: {@code PAYMENT_PENDING} orders requested at or before {@code cutoff}, oldest
     * first, {@code FOR UPDATE SKIP LOCKED} (index {@code ix_aircraft_order_pending_since}).
     */
    @Query(value = "SELECT * FROM aircraft_order WHERE status = 'PAYMENT_PENDING' AND requested_at <= :cutoff"
            + " ORDER BY requested_at, order_id LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<AircraftOrderJpaEntity> findOverdueForUpdateSkipLocked(@Param("cutoff") Instant cutoff,
                                                                @Param("limit") int limit);
}
