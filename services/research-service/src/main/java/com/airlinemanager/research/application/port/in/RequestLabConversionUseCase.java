package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.PlayerId;

/** {@code POST /api/research/lab/conversions}: convert R$ into CASH at today's rate, once per game day. */
public interface RequestLabConversionUseCase {

    /**
     * @throws com.airlinemanager.research.domain.exception.LabAmountOutOfRangeException outside the range (400)
     * @throws com.airlinemanager.research.domain.exception.LabLimitException            already converted today (409)
     */
    LabConversion convert(PlayerId playerId, long rp);
}
