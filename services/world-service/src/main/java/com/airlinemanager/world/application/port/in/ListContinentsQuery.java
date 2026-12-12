package com.airlinemanager.world.application.port.in;

import java.util.List;

public interface ListContinentsQuery {

    /** All six continents in the order AF, AS, EU, NA, SA, OC, each with its country and airport counts. */
    List<ContinentSummary> listContinents();
}
