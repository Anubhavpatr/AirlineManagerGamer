package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.CharacteristicBonusRules;
import com.airlinemanager.operations.domain.model.CharacteristicValues;
import com.airlinemanager.operations.domain.model.CharacteristicsRule;
import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.FlightSample;
import com.airlinemanager.operations.domain.model.SeatClass;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 9 brief, B4: each characteristic at its bounds and clamps with {@code A}, each bonus at 0, 500, 1000. */
class CharacteristicsRuleTest {

    static final CharacteristicsRule RULE = new CharacteristicsRule(CharacteristicBonusRules.defaults());
    static final Fares REFERENCE = new Fares(100, 260, 450);
    static final SpendingLevel ZERO = SpendingLevel.NEUTRAL;

    static FlightSample economy(Fares fares) {
        return new FlightSample(new Seats(100, 0, 0), 100, 1, 7, null, fares, REFERENCE);
    }

    static FlightSample flight(Seats seats, int perWeek, Integer roundTrip) {
        return new FlightSample(seats, seats.cabinUnits(), 1, perWeek, roundTrip, REFERENCE, REFERENCE);
    }

    static int value(List<FlightSample> flights, SpendingLevel level, Map<Characteristic, Integer> a, Characteristic c) {
        return RULE.compute(flights, level, a).of(c);
    }

    @Test
    void withoutAFlightEveryValueIsFiveHundredPlusItsResearchPoints() {
        CharacteristicValues v = RULE.compute(List.of(), new SpendingLevel(-500),
                Map.of(Characteristic.COMFORT, 40, Characteristic.EXTRAS, 600));
        assertThat(v.of(Characteristic.VALUE_FOR_MONEY)).isEqualTo(500);
        assertThat(v.of(Characteristic.COMFORT)).isEqualTo(540);
        assertThat(v.of(Characteristic.EXTRAS)).isEqualTo(1000); // clamped
        assertThat(v.of(Characteristic.ONBOARD_EXPERIENCE)).isEqualTo(500); // L does not apply without flights
        assertThat(v.of(Characteristic.SAFETY)).isEqualTo(500);
        // an aircraft that did not fly that day counts as no flight
        assertThat(RULE.compute(List.of(new FlightSample(new Seats(100, 0, 0), 100, 0, 7, null, REFERENCE, REFERENCE)),
                ZERO, Map.of()).of(Characteristic.COMFORT)).isEqualTo(500);
    }

    @Test
    void valueForMoneyFollowsTheFareToReferenceRatio() {
        assertThat(value(List.of(economy(REFERENCE)), ZERO, Map.of(), Characteristic.VALUE_FOR_MONEY)).isEqualTo(500);
        assertThat(value(List.of(economy(new Fares(50, 130, 225))), ZERO, Map.of(), Characteristic.VALUE_FOR_MONEY))
                .isEqualTo(1000);
        assertThat(value(List.of(economy(new Fares(200, 520, 900))), ZERO, Map.of(), Characteristic.VALUE_FOR_MONEY))
                .isEqualTo(0); // −500 clamped
        assertThat(value(List.of(economy(REFERENCE)), ZERO, Map.of(Characteristic.VALUE_FOR_MONEY, 100),
                Characteristic.VALUE_FOR_MONEY)).isEqualTo(600);
        assertThat(value(List.of(economy(new Fares(50, 130, 225))), ZERO, Map.of(Characteristic.VALUE_FOR_MONEY, 300),
                Characteristic.VALUE_FOR_MONEY)).isEqualTo(1000);
        // seat-weighted: 100 seats at the reference, 100 at 1.5 × reference → R = 1.25 → 250
        assertThat(value(List.of(economy(REFERENCE), economy(new Fares(150, 390, 675))), ZERO, Map.of(),
                Characteristic.VALUE_FOR_MONEY)).isEqualTo(250);
    }

    @Test
    void comfortFollowsThePremiumShareOfTheCabinAndHalfTheSpendingLevel() {
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 7, null)), ZERO, Map.of(), Characteristic.COMFORT)).isZero();
        assertThat(value(List.of(flight(new Seats(60, 20, 0), 7, null)), ZERO, Map.of(), Characteristic.COMFORT))
                .isEqualTo(800); // P = 40 / 100
        assertThat(value(List.of(flight(new Seats(60, 20, 0), 7, null)), new SpendingLevel(-100), Map.of(),
                Characteristic.COMFORT)).isEqualTo(750);
        assertThat(value(List.of(flight(new Seats(0, 50, 0), 7, null)), ZERO, Map.of(), Characteristic.COMFORT))
                .isEqualTo(1000); // P = 1 → 2000 clamped
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 7, null)), new SpendingLevel(500),
                Map.of(Characteristic.COMFORT, 30), Characteristic.COMFORT)).isEqualTo(280);
    }

    @Test
    void reliabilityFollowsTheUtilisation() {
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 14, null)), ZERO, Map.of(), Characteristic.RELIABILITY))
                .isEqualTo(500); // U = 0.8 without a round trip
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 14, 480)), ZERO, Map.of(), Characteristic.RELIABILITY))
                .isEqualTo(833); // U = 6,720 / 10,080
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 14, 720)), ZERO, Map.of(), Characteristic.RELIABILITY))
                .isZero(); // U = 1
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 28, 720)), ZERO, Map.of(), Characteristic.RELIABILITY))
                .isZero(); // U capped at 1
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 1, 60)), ZERO, Map.of(), Characteristic.RELIABILITY))
                .isEqualTo(1000); // clamped
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 14, null)), new SpendingLevel(200),
                Map.of(Characteristic.RELIABILITY, 50), Characteristic.RELIABILITY)).isEqualTo(650);
        // mean over aircraft: 0.8 and 1.0 → 0.9 → 250
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 14, null), flight(new Seats(100, 0, 0), 14, 720)), ZERO,
                Map.of(), Characteristic.RELIABILITY)).isEqualTo(250);
    }

    @Test
    void onboardExperienceIsFiveHundredPlusTheLevelAndPoints() {
        List<FlightSample> one = List.of(flight(new Seats(100, 0, 0), 7, null));
        assertThat(value(one, new SpendingLevel(-500), Map.of(), Characteristic.ONBOARD_EXPERIENCE)).isZero();
        assertThat(value(one, new SpendingLevel(250), Map.of(), Characteristic.ONBOARD_EXPERIENCE)).isEqualTo(750);
        assertThat(value(one, new SpendingLevel(500), Map.of(Characteristic.ONBOARD_EXPERIENCE, 300),
                Characteristic.ONBOARD_EXPERIENCE)).isEqualTo(1000);
    }

    @Test
    void extrasFollowTheEconomyShareMinusTheLevel() {
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 7, null)), ZERO, Map.of(), Characteristic.EXTRAS))
                .isEqualTo(500);
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 7, null)), new SpendingLevel(-200), Map.of(),
                Characteristic.EXTRAS)).isEqualTo(700);
        assertThat(value(List.of(flight(new Seats(60, 20, 0), 7, null)), ZERO, Map.of(), Characteristic.EXTRAS))
                .isEqualTo(250); // E = 0.75
        assertThat(value(List.of(flight(new Seats(0, 50, 0), 7, null)), new SpendingLevel(500), Map.of(),
                Characteristic.EXTRAS)).isZero(); // −1000 clamped
        assertThat(value(List.of(flight(new Seats(100, 0, 0), 7, null)), new SpendingLevel(-500),
                Map.of(Characteristic.EXTRAS, 300), Characteristic.EXTRAS)).isEqualTo(1000);
    }

    @Test
    void safetyIsAlwaysFiveHundred() {
        assertThat(value(List.of(flight(new Seats(0, 50, 0), 7, 720)), new SpendingLevel(500), Map.of(),
                Characteristic.SAFETY)).isEqualTo(500);
    }

    @ParameterizedTest
    @CsvSource({"0,800,-800", "250,800,-400", "500,800,0", "750,800,400", "1000,800,800", "1000,1000,1000",
            "0,500,-500", "501,800,2", "499,800,-2"})
    void bonusesAreLinearFromMinusMaxAtZeroToMaxAtAThousand(int value, int max, int expected) {
        assertThat(CharacteristicsRule.bonusBp(value, max)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"0,0.00", "500,0.00", "501,0.00", "750,2.00", "900,3.20", "1000,4.00"})
    void extrasPayNothingUpToFiveHundredThenUpToFourCash(int value, String expected) {
        assertThat(CharacteristicsRule.extrasPerPassenger(value, new BigDecimal("4"))).isEqualByComparingTo(expected);
    }

    @Test
    void effectsSumTheDemandBonusesByClassAndRouteLength() {
        CharacteristicValues v = RULE.compute(List.of(), ZERO, Map.of(Characteristic.VALUE_FOR_MONEY, 500,
                Characteristic.COMFORT, 250, Characteristic.ONBOARD_EXPERIENCE, 500, Characteristic.EXTRAS, 500));
        // VFM 1000 (+800), COMFORT 750 (+500), RELIABILITY 500 (0), ONBOARD 1000 (+800), EXTRAS 1000 (4.00)
        DayEffects e = RULE.effects(v, new SpendingLevel(-100));
        assertThat(e.demandBp(SeatClass.ECONOMY, 1000)).isEqualTo(800);
        assertThat(e.demandBp(SeatClass.ECONOMY, 3000)).isEqualTo(800); // long haul: onboard, not value for money
        assertThat(e.demandBp(SeatClass.BUSINESS, 1000)).isEqualTo(500);
        assertThat(e.demandBp(SeatClass.FIRST, 5000)).isEqualTo(1300);
        assertThat(e.extrasPerPassenger()).isEqualByComparingTo("4.00");
        assertThat(e.costMultiplier()).isEqualByComparingTo("0.99");
        assertThat(DayEffects.percent(e.premiumBp())).isEqualByComparingTo("5.00");
        assertThat(e.boostedWeeklyDemand(6000, SeatClass.ECONOMY, 1000)).isEqualTo(6480);
        assertThat(DayEffects.NEUTRAL.boostedWeeklyDemand(6000, SeatClass.FIRST, 9000)).isEqualTo(6000);
    }
    // --- round 12 (brief T-f): the staff training term T[c] ---------------------------------------------

    static Map<Characteristic, Integer> allSix(int value) {
        java.util.EnumMap<Characteristic, Integer> m = new java.util.EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            m.put(c, value);
        }
        return m;
    }

    @Test
    void trainingPointsAddToEveryValueIncludingSafety() {
        CharacteristicValues none = RULE.compute(List.of(), ZERO, Map.of(Characteristic.COMFORT, 40), Map.of(),
                Map.of());
        CharacteristicValues trained = RULE.compute(List.of(), ZERO, Map.of(Characteristic.COMFORT, 40), Map.of(),
                allSix(30));
        for (Characteristic c : Characteristic.values()) {
            assertThat(trained.of(c)).as(c.name()).isEqualTo(none.of(c) + 30);
        }
        assertThat(trained.of(Characteristic.COMFORT)).isEqualTo(570); // 500 + A 40 + T 30
        assertThat(trained.of(Characteristic.SAFETY)).isEqualTo(530); // 500 + S 0 + T 30; A[SAFETY] stays 0
    }

    @Test
    void safetyIsFiveHundredPlusServicesPlusTrainingEvenWithResearchPoints() {
        CharacteristicValues v = RULE.compute(List.of(flight(new Seats(100, 0, 0), 7, null)), ZERO,
                Map.of(Characteristic.SAFETY, 300), Map.of(Characteristic.SAFETY, -20), Map.of(Characteristic.SAFETY, 150));
        assertThat(v.of(Characteristic.SAFETY)).isEqualTo(630);
    }

    @Test
    void withFlightsTheTrainingTermIsAddedToTheFormulaThenClamped() {
        List<FlightSample> flights = List.of(economy(REFERENCE));
        int base = RULE.compute(flights, ZERO, Map.of()).of(Characteristic.VALUE_FOR_MONEY);
        assertThat(RULE.compute(flights, ZERO, Map.of(), Map.of(), Map.of(Characteristic.VALUE_FOR_MONEY, 150))
                .of(Characteristic.VALUE_FOR_MONEY)).isEqualTo(base + 150);
        assertThat(RULE.compute(flights, ZERO, Map.of(Characteristic.VALUE_FOR_MONEY, 900), Map.of(),
                Map.of(Characteristic.VALUE_FOR_MONEY, 150)).of(Characteristic.VALUE_FOR_MONEY)).isEqualTo(1000);
        assertThat(RULE.compute(List.of(), ZERO, Map.of(), Map.of(Characteristic.EXTRAS, -900),
                Map.of(Characteristic.EXTRAS, 100)).of(Characteristic.EXTRAS)).isZero(); // 500 - 900 + 100 clamped
    }

    @Test
    void negativeOrMissingTrainingPointsCountAsZero() {
        CharacteristicValues v = RULE.compute(List.of(), ZERO, Map.of(), Map.of(),
                Map.of(Characteristic.COMFORT, -50));
        assertThat(v.of(Characteristic.COMFORT)).isEqualTo(500);
        assertThat(v.of(Characteristic.RELIABILITY)).isEqualTo(500);
    }
}
