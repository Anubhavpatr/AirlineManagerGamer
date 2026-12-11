package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.domain.model.Iata;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Game clock and airport reference data. Same for every player; a valid token is still required. */
@RestController
@RequestMapping("/api/world")
class WorldController {

    private final GetGameClockQuery getClock;
    private final ListAirportsQuery listAirports;
    private final GetAirportQuery getAirport;

    WorldController(GetGameClockQuery getClock, ListAirportsQuery listAirports, GetAirportQuery getAirport) {
        this.getClock = getClock;
        this.listAirports = listAirports;
        this.getAirport = getAirport;
    }

    @GetMapping("/clock")
    ClockResponse clock() {
        return ClockResponse.from(getClock.getClock());
    }

    @GetMapping("/airports")
    List<AirportResponse> airports(@RequestParam(name = "q", required = false) String q) {
        return listAirports.listAirports(q).stream().map(AirportResponse::from).toList();
    }

    @GetMapping("/airports/{iata}")
    AirportResponse airport(@PathVariable String iata) {
        return AirportResponse.from(getAirport.getAirport(Iata.parse(iata)));
    }
}
