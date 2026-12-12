package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.domain.model.LabConversion;

/**
 * {@code GET /api/research/lab/conversions/{id}} (frozen contract; {@code ratePerMille}, {@code gameDay}
 * and {@code cancelReason} are additive). {@code cash} is the CASH credited (or to be credited).
 */
record ConversionResponse(String conversionId, String status, long rp, long cash, int ratePerMille, String gameDay,
                          String cancelReason) {

    static ConversionResponse from(LabConversion c) {
        return new ConversionResponse(c.id().toString(), c.status().name(), c.rp(), c.cash(), c.ratePerMille(),
                c.gameDay().toString(), c.cancelReason().orElse(null));
    }
}
