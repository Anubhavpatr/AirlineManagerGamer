package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.MarketTerms;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.operations.domain.model.StudyKind;
import com.airlinemanager.operations.domain.model.StudyResult;
import com.airlinemanager.operations.domain.model.StudyStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Maps {@link MarketStudy}; the result is stored as JSON in the shape of the domain's result records. */
@Repository
class MarketStudyPersistenceAdapter implements MarketStudyRepository {

    private final MarketStudySpringDataRepository repository;
    private final ObjectMapper objectMapper;

    MarketStudyPersistenceAdapter(MarketStudySpringDataRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<MarketStudy> findById(StudyId id) {
        return repository.findById(id.value()).map(this::toDomain);
    }

    @Override
    public Optional<MarketStudy> findByDebitRequestIdForUpdate(RequestId requestId) {
        return repository.findByDebitRequestIdForUpdate(requestId.value()).map(this::toDomain);
    }

    @Override
    public List<MarketStudy> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
        return repository.findOverdueForUpdateSkipLocked(cutoff, limit).stream().map(this::toDomain).toList();
    }

    @Override
    public void save(MarketStudy s) {
        MarketStudyJpaEntity entity = repository.findById(s.id().value()).orElseGet(() -> {
            Fares f = s.fares().orElse(null);
            return MarketStudyJpaEntity.newRow(s.id().value(), s.playerId().value(), s.kind().name(),
                    s.routeId().map(RouteId::value).orElse(null), s.from().code(), s.to().code(),
                    s.terms().distanceKm(), s.terms().fromSize().value(), s.terms().toSize().value(),
                    f == null ? null : f.economy(), f == null ? null : f.business(), f == null ? null : f.first(),
                    s.cost(), s.baseCost(), s.discountPercent(), s.debitRequestId().value(), s.requestedAt());
        });
        entity.apply(s.status().name(), s.cancelReason().orElse(null),
                s.refundRequestId().map(RequestId::value).orElse(null), s.completedAt().orElse(null),
                s.cancelledAt().orElse(null), s.gameDay().orElse(null), s.result().map(this::toJson).orElse(null));
        repository.saveAndFlush(entity);
    }

    private String toJson(StudyResult result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot write a study result", e);
        }
    }

    private StudyResult fromJson(StudyKind kind, String json) {
        if (json == null) {
            return null;
        }
        try {
            return kind == StudyKind.AUDIT ? objectMapper.readValue(json, StudyResult.Audit.class)
                    : objectMapper.readValue(json, StudyResult.Simulation.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read a study result", e);
        }
    }

    private MarketStudy toDomain(MarketStudyJpaEntity e) {
        StudyKind kind = StudyKind.valueOf(e.getKind());
        Fares fares = e.getEconomyFare() == null ? null
                : new Fares(e.getEconomyFare(), e.getBusinessFare(), e.getFirstFare());
        return MarketStudy.restore(new StudyId(e.getId()), new PlayerId(e.getPlayerId()), kind,
                e.getRouteId() == null ? null : new RouteId(e.getRouteId()), new Iata(e.getFromIata()),
                new Iata(e.getToIata()),
                new MarketTerms(e.getDistanceKm(), new MarketSize(e.getFromSize()), new MarketSize(e.getToSize())),
                fares, e.getCost(), e.getBaseCost(), e.getDiscountPercent(), new RequestId(e.getDebitRequestId()),
                StudyStatus.valueOf(e.getStatus()),
                e.getCancelReason(), e.getRefundRequestId() == null ? null : new RequestId(e.getRefundRequestId()),
                e.getRequestedAt(), e.getCompletedAt(), e.getCancelledAt(), e.getGameDay(),
                fromJson(kind, e.getResult()));
    }
}
