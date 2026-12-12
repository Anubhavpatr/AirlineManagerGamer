package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.PlayerId;

import java.util.List;

/** The work of job {@code research.payment-timeout}: give up on R$ debits with no answer in time. */
public interface CancelOverduePaymentsUseCase {

    int MAX_BATCH = 25;

    List<PlayerId> claimOverdueResearch(PlayerId after, int limit);

    /** One mini transaction: the player's overdue research back to AVAILABLE. */
    JobRowOutcome cancelOverdueResearch(PlayerId playerId);

    List<ConversionId> claimOverdueConversions(ConversionId after, int limit);

    /** One mini transaction: the overdue conversion CANCELLED. */
    JobRowOutcome cancelOverdueConversion(ConversionId conversionId);
}
