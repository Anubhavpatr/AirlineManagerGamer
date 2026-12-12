package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.PlayerId;

/** Read side of the Lab. */
public interface GetLabQuery {

    LabView lab(PlayerId playerId);

    /** @throws com.airlinemanager.research.domain.exception.LabConversionNotFoundException unknown or foreign id */
    LabConversion conversion(PlayerId playerId, ConversionId conversionId);
}
