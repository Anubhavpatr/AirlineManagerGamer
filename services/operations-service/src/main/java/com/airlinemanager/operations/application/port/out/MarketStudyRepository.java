package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.StudyId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** {@link MarketStudy} aggregates. */
public interface MarketStudyRepository {

    Optional<MarketStudy> findById(StudyId id);

    /** {@code PESSIMISTIC_WRITE}, by the fee's request id. */
    Optional<MarketStudy> findByDebitRequestIdForUpdate(RequestId requestId);

    /** Pending studies requested at or before {@code cutoff}, oldest first, {@code FOR UPDATE SKIP LOCKED}. */
    List<MarketStudy> findOverdueForUpdateSkipLocked(Instant cutoff, int limit);

    void save(MarketStudy study);
}
