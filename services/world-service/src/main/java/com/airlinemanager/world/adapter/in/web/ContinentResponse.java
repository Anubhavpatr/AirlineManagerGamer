package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.application.port.in.ContinentSummary;

/** Step 1 of the airport browser (ADR 0014). */
record ContinentResponse(String code, String name, int countries, int airports) {

    static ContinentResponse from(ContinentSummary s) {
        return new ContinentResponse(s.continent().code(), s.continent().displayName(), s.countries(), s.airports());
    }
}
