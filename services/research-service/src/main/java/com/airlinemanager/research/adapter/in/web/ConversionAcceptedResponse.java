package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.domain.model.LabConversion;

/** {@code 202} of a Lab conversion: {@code expectedCash} at today's rate. */
record ConversionAcceptedResponse(String conversionId, String status, long rp, long expectedCash) {

    static ConversionAcceptedResponse from(LabConversion c) {
        return new ConversionAcceptedResponse(c.id().toString(), c.status().name(), c.rp(), c.cash());
    }
}
