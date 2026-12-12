package com.airlinemanager.operations.adapter.out.world;

import com.airlinemanager.operations.domain.exception.AirportsUnavailableException;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** World's {@code AirportResponse} with and without the round 7 {@code marketSize}. */
class WorldAirportCatalogueTest {

    static final Iata DXB = new Iata("DXB");

    WorldAirportV1 parse(String json) throws Exception {
        return JsonMapper.builder().build().readValue(json, WorldAirportV1.class);
    }

    @Test
    void readsMarketSize() throws Exception {
        AirportSnapshot snapshot = WorldAirportCatalogue.toSnapshot(DXB, parse("""
                {"iata":"DXB","name":"Dubai","city":"Dubai","country":"AE","latitude":25.25,"longitude":55.36,
                 "trafficStars":5,"marketSize":9}"""));
        assertThat(snapshot).isEqualTo(new AirportSnapshot(DXB, 25.25, 55.36, 5, new MarketSize(9)));
    }

    @Test
    void aWorldWithoutMarketSizesMeansSizeFive() throws Exception {
        AirportSnapshot snapshot = WorldAirportCatalogue.toSnapshot(DXB, parse("""
                {"iata":"DXB","latitude":25.25,"longitude":55.36,"trafficStars":5}"""));
        assertThat(snapshot.marketSize()).isEqualTo(MarketSize.DEFAULT);
    }

    @Test
    void anUnexpectedAnswerIsUnavailableNotTrusted() throws Exception {
        assertThatThrownBy(() -> WorldAirportCatalogue.toSnapshot(DXB, parse("""
                {"iata":"LHR","latitude":51.47,"longitude":-0.45,"trafficStars":5}""")))
                .isInstanceOf(AirportsUnavailableException.class);
        assertThatThrownBy(() -> WorldAirportCatalogue.toSnapshot(DXB, parse("""
                {"iata":"DXB","latitude":25.25,"longitude":55.36}""")))
                .isInstanceOf(AirportsUnavailableException.class);
        assertThatThrownBy(() -> WorldAirportCatalogue.toSnapshot(DXB, parse("""
                {"iata":"DXB","latitude":25.25,"longitude":55.36,"trafficStars":5,"marketSize":11}""")))
                .isInstanceOf(AirportsUnavailableException.class);
    }
}
