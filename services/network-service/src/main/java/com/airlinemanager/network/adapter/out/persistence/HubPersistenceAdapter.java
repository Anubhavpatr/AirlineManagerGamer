package com.airlinemanager.network.adapter.out.persistence;

import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.domain.exception.HubAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportMarket;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class HubPersistenceAdapter implements HubRepository {

    static final String PLAYER_LOCK_NAMESPACE = "network.hub.player";
    static final String OPEN_AIRPORT_INDEX = "ux_hub_open_airport";
    static final String FREE_INDEX = "ux_hub_free";
    private static final List<String> OWNED_STATUSES = Arrays.stream(HubStatus.values())
            .filter(HubStatus::isOwned).map(Enum::name).toList();

    private final HubSpringDataRepository repository;
    private final EntityManager entityManager;

    HubPersistenceAdapter(HubSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockPlayerHubs(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(PLAYER_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public boolean existsOwned(PlayerId playerId, Iata iata) {
        return repository.existsByPlayerIdAndIataAndStatusIn(playerId.value(), iata.code(), OWNED_STATUSES);
    }

    @Override
    public int countOwned(PlayerId playerId) {
        return Math.toIntExact(repository.countByPlayerIdAndStatusIn(playerId.value(), OWNED_STATUSES));
    }

    @Override
    public Optional<Hub> findById(HubId id) {
        return repository.findById(id.value()).map(HubPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Hub> findByIdForUpdate(HubId id) {
        return repository.findByIdForUpdate(id.value()).map(HubPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Hub> findActiveByPlayerAndIata(PlayerId playerId, Iata iata) {
        return repository.findFirstByPlayerIdAndIataAndStatus(playerId.value(), iata.code(), HubStatus.ACTIVE.name())
                .map(HubPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Hub> findByDebitRequestIdForUpdate(RequestId requestId) {
        return repository.findByDebitRequestIdForUpdate(requestId.value()).map(HubPersistenceAdapter::toDomain);
    }

    @Override
    public List<Hub> findByPlayer(PlayerId playerId) {
        return repository.findByPlayerIdOrderByRequestedAtAscHubIdAsc(playerId.value()).stream()
                .map(HubPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<Hub> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
        return repository.findOverdueForUpdateSkipLocked(cutoff, limit).stream().map(HubPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<HubId> findPendingRequestedAtOrBefore(Instant cutoff, int limit) {
        return repository.findIdsByStatusRequestedAtOrBefore(HubStatus.PENDING_PAYMENT.name(), cutoff,
                PageRequest.of(0, limit)).stream().map(HubId::new).toList();
    }

    /** Updates the row loaded in this transaction, or inserts a new one; flushes so index violations surface here. */
    @Override
    public Hub save(Hub hub) {
        HubJpaEntity entity = repository.findById(hub.id().value()).orElseGet(() -> newRow(hub));
        entity.apply(hub.status().name(),
                hub.cancelReason().map(CancelReason::code).orElse(null),
                hub.refundRequestId().map(RequestId::value).orElse(null),
                hub.activeAt().orElse(null),
                hub.cancelledAt().orElse(null));
        try {
            return toDomain(repository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException e) {
            if (mentions(e, OPEN_AIRPORT_INDEX) || mentions(e, FREE_INDEX)) {
                throw new HubAlreadyExistsException(hub.iata());
            }
            throw e;
        }
    }

    private static HubJpaEntity newRow(Hub hub) {
        AirportProfile a = hub.airport();
        AirportMarket m = a.market();
        return HubJpaEntity.newRow(hub.id().value(), hub.playerId().value(),
                new HubJpaEntity.Airport(a.iata().code(), a.name(), a.city(), a.countryCode(), a.countryName(),
                        a.continent(), m.location().latitude(), m.location().longitude(), m.runwayCategory(),
                        m.annualPassengers(), m.trafficStars(), m.taxPerFlight()),
                hub.price().amount(), hub.free(), hub.debitRequestId().map(RequestId::value).orElse(null),
                hub.requestedAt());
    }

    private static boolean mentions(Throwable e, String text) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static Hub toDomain(HubJpaEntity e) {
        HubJpaEntity.Airport a = e.getAirport();
        AirportProfile airport = new AirportProfile(
                new AirportMarket(new AirportRef(new Iata(a.iata()), new Coordinates(a.latitude(), a.longitude())),
                        a.runwayCategory(), a.annualPassengers(), a.trafficStars(), a.taxPerFlight()),
                a.name(), a.city(), a.countryCode(), a.countryName(), a.continent());
        UUID debit = e.getDebitRequestId();
        UUID refund = e.getRefundRequestId();
        return Hub.restore(new HubId(e.getId()), new PlayerId(e.getPlayerId()), airport, Money.cash(e.getPrice()),
                e.isFree(), debit == null ? null : new RequestId(debit), HubStatus.valueOf(e.getStatus()),
                e.getCancelReason() == null ? null : new CancelReason(e.getCancelReason()),
                refund == null ? null : new RequestId(refund), e.getRequestedAt(), e.getActiveAt(),
                e.getCancelledAt());
    }
}
