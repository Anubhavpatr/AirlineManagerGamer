package com.airlinemanager.research.application.port.out;

import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** {@code lab_conversion} rows. */
public interface LabConversionRepository {

    /** Advisory xact lock {@code research.lab:<playerId>}: serialises the one-per-day check and the insert. */
    void lockForCreation(PlayerId playerId);

    /** A conversion of the player on {@code gameDay} that is not CANCELLED. */
    boolean hasLiveConversionOn(PlayerId playerId, LocalDate gameDay);

    Optional<LabConversion> findById(ConversionId id);

    /** The conversion whose debit or credit request id this is, {@code PESSIMISTIC_WRITE}. */
    Optional<LabConversion> findByRequestIdForUpdate(RequestId requestId);

    /** PAYMENT_PENDING conversions after {@code after} requested at or before {@code cutoff}, {@code SKIP LOCKED}. */
    List<ConversionId> claimOverdueSkipLocked(ConversionId after, Instant cutoff, int limit);

    Optional<LabConversion> findForUpdateSkipLocked(ConversionId id);

    /** Inserts a new conversion or updates an existing one. */
    void save(LabConversion conversion);
}
