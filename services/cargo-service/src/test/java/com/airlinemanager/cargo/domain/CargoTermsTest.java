package com.airlinemanager.cargo.domain;

import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.MarketSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 13 brief C-b: demand, the reference rate, the rate's range and its effect, revenue and flight costs. */
class CargoTermsTest {

    static final CargoTerms DXB_LHR = new CargoTerms(5_500, new MarketSize(10), new MarketSize(10));

    static CargoTerms km(long km) {
        return new CargoTerms(km, new MarketSize(9), new MarketSize(4));
    }

    @ParameterizedTest
    @CsvSource({"0,39,60", "999,39,159", "1000,65,160", "3999,65,459", "4000,91,460", "5837,91,643"})
    void demandFollowsTheDistanceBandAndTheReferenceRateTheDistance(long km, long demand, long rate) {
        assertThat(km(km).demandPerDay()).isEqualTo(demand);
        assertThat(km(km).referenceRate()).isEqualTo(rate);
    }

    @Test
    void aMissingMarketSizeCountsAsFive() {
        assertThat(new CargoTerms(5_500, MarketSize.orDefault(null), new MarketSize(10)).demandPerDay())
                .isEqualTo(105);
    }

    @Test
    void theRateRangeRoundsTheLowerHalfUp() {
        CargoTerms odd = km(10); // reference rate 61
        assertThat(odd.minRate()).isEqualTo(31);
        assertThat(odd.maxRate()).isEqualTo(122);
        assertThat(odd.allows(30)).isFalse();
        assertThat(odd.allows(31)).isTrue();
        assertThat(odd.allows(122)).isTrue();
        assertThat(odd.allows(123)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"305,15000,210", "610,10000,140", "915,5000,70", "1220,0,0", "1,15000,210", "5000,0,0",
            "700,8525,119"})
    void demandFallsAsTheRateRises(long rate, long factorBp, long demand) {
        assertThat(DXB_LHR.rateFactorBp(rate)).isEqualTo(factorBp);
        assertThat(DXB_LHR.demandAt(rate)).isEqualTo(demand);
    }

    @Test
    void coverageMovesTheCapturedDemandByTenPercent() {
        assertThat(DXB_LHR.demandCaptured(610, 0)).isEqualTo(126);
        assertThat(DXB_LHR.demandCaptured(610, 500)).isEqualTo(140);
        assertThat(DXB_LHR.demandCaptured(610, 1_000)).isEqualTo(154);
    }

    @Test
    void transitMovesTheRevenueByTenPercent() {
        assertThat(CargoTerms.revenue(120, 610, 0)).isEqualTo(65_880);
        assertThat(CargoTerms.revenue(120, 610, 500)).isEqualTo(73_200);
        assertThat(CargoTerms.revenue(120, 610, 1_000)).isEqualTo(80_520);
        assertThat(CargoTerms.revenue(1, 61, 525)).isEqualTo(61); // 61.305 rounds down
    }

    @Test
    void aRoundTripCostsAFixedPartAndTheTonneKilometres() {
        assertThat(DXB_LHR.flightCost(60)).isEqualTo(16_800);
        assertThat(km(39).flightCost(1)).isEqualTo(300);
    }
}
