package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.application.port.in.LabView;

/** {@code GET /api/research/lab} (frozen contract; {@code gameDay} is additive). */
record LabResponse(int ratePerMille, long minRp, long maxRp, boolean convertedToday, String gameDay) {

    static LabResponse from(LabView v) {
        return new LabResponse(v.ratePerMille(), v.minRp(), v.maxRp(), v.convertedToday(), v.gameDay().toString());
    }
}
