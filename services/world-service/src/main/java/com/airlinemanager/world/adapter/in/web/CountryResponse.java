package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.application.port.in.CountrySummary;

/** Step 2 of the airport browser (ADR 0014). {@code code} is the ISO code used as {@code countryCode}. */
record CountryResponse(String code, String name, String continent, int airports) {

    static CountryResponse from(CountrySummary s) {
        return new CountryResponse(s.country().code().code(), s.country().name(),
                s.country().continent().code(), s.airports());
    }
}
