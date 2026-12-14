package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.exception.InvalidServiceSettingException;
import com.airlinemanager.operations.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.operations.domain.exception.ServiceSettingLockedException;
import com.airlinemanager.operations.domain.model.AircraftFlights;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.CharacteristicBonusRules;
import com.airlinemanager.operations.domain.model.CharacteristicValues;
import com.airlinemanager.operations.domain.model.CharacteristicsRule;
import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.FlightSample;
import com.airlinemanager.operations.domain.model.PassengerService;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteDayCalculator;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.ServiceCatalogue;
import com.airlinemanager.operations.domain.model.ServiceGroup;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.operations.domain.model.ServiceSide;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.CALCULATOR;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static com.airlinemanager.operations.domain.model.Characteristic.COMFORT;
import static com.airlinemanager.operations.domain.model.Characteristic.EXTRAS;
import static com.airlinemanager.operations.domain.model.Characteristic.ONBOARD_EXPERIENCE;
import static com.airlinemanager.operations.domain.model.Characteristic.RELIABILITY;
import static com.airlinemanager.operations.domain.model.Characteristic.SAFETY;
import static com.airlinemanager.operations.domain.model.Characteristic.VALUE_FOR_MONEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round 11 brief S-a to S-c ("Tests CI must run", domain): every service at −2, 0 and +2 (points and cost), clamping
 * at 0 and 1000 with services, SAFETY with services, a line's cost floor at 0, the cooldown and next-day rule, locked
 * ±2.
 */
class ServicesTest {

    static final CharacteristicsRule RULE = new CharacteristicsRule(CharacteristicBonusRules.defaults());
    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final Instant TEN_AM = Instant.parse("2026-12-14T10:00:00Z");
    static final Duration DAY = Duration.ofDays(1);
    static final Fares REFERENCE = new Fares(130, 338, 585);

    // --- catalogue (S-a) --------------------------------------------------------------------------------

    @Test
    void theCatalogueIsTheBriefsTable() {
        assertThat(ServiceCatalogue.ALL).extracting(PassengerService::serviceId).containsExactly(ServiceId.values());
        assertThat(ServiceCatalogue.ALL).filteredOn(s -> s.group() == ServiceGroup.GROUND).hasSize(4);
        assertThat(ServiceCatalogue.ALL).filteredOn(s -> s.group() == ServiceGroup.CABIN).hasSize(4);
        assertThat(ServiceCatalogue.ALL).filteredOn(s -> s.group() == ServiceGroup.PARTNERS).hasSize(4);
        assertThat(ServiceCatalogue.ALL).allMatch(s -> s.counter() == VALUE_FOR_MONEY);
        assertThat(row(ServiceId.DESKS)).isEqualTo(List.of(RELIABILITY, 12, 6, 1));
        assertThat(row(ServiceId.LOUNGES)).isEqualTo(List.of(COMFORT, 14, 7, 2));
        assertThat(row(ServiceId.BAGGAGE)).isEqualTo(List.of(RELIABILITY, 10, 5, 1));
        assertThat(row(ServiceId.GATES)).isEqualTo(List.of(ONBOARD_EXPERIENCE, 8, 4, 1));
        assertThat(row(ServiceId.SEAT_PITCH)).isEqualTo(List.of(COMFORT, 16, 8, 2));
        assertThat(row(ServiceId.CATERING)).isEqualTo(List.of(ONBOARD_EXPERIENCE, 14, 7, 2));
        assertThat(row(ServiceId.ENTERTAINMENT)).isEqualTo(List.of(ONBOARD_EXPERIENCE, 12, 6, 1));
        assertThat(row(ServiceId.CREW_RATIO)).isEqualTo(List.of(SAFETY, 10, 5, 2));
        assertThat(row(ServiceId.STOPOVERS)).isEqualTo(List.of(EXTRAS, 14, 6, 1));
        assertThat(row(ServiceId.RAIL_LINKS)).isEqualTo(List.of(EXTRAS, 10, 4, 1));
        assertThat(row(ServiceId.CLUB)).isEqualTo(List.of(EXTRAS, 12, 5, 1));
        assertThat(row(ServiceId.SAFETY_AUDITS)).isEqualTo(List.of(SAFETY, 14, 5, 1));
    }

    static List<Object> row(ServiceId id) {
        PassengerService s = ServiceCatalogue.of(id);
        return List.of(s.main(), s.mainPerStep(), s.counterPerStep(), s.costPerStep());
    }

    // --- points and cost of each service at −2, 0, +2 (S-a, S-b) ---------------------------------------

    @ParameterizedTest
    @EnumSource(ServiceId.class)
    void everyServiceAtMinusTwoZeroAndPlusTwo(ServiceId id) {
        PassengerService s = ServiceCatalogue.of(id);
        for (int setting : new int[] {-2, 0, 2}) {
            ServiceSettings settings = new ServiceSettings(Map.of(id, setting));
            Map<Characteristic, Integer> points = settings.points();
            assertThat(points.get(s.main())).as(id + " main at " + setting).isEqualTo(setting * s.mainPerStep());
            assertThat(points.get(VALUE_FOR_MONEY)).as(id + " counter at " + setting)
                    .isEqualTo(-setting * s.counterPerStep());
            for (Characteristic other : Characteristic.values()) {
                if (other != s.main() && other != VALUE_FOR_MONEY) {
                    assertThat(points.get(other)).as(id + " " + other).isZero();
                }
            }
            assertThat(settings.costPerPassenger()).as(id + " cost at " + setting)
                    .isEqualTo((long) setting * s.costPerStep());
        }
    }

    @Test
    void pointsAndCostsAddUpOverTheTwelveServices() {
        EnumMap<ServiceId, Integer> all = new EnumMap<>(ServiceId.class);
        for (ServiceId id : ServiceId.values()) {
            all.put(id, 2);
        }
        ServiceSettings premium = new ServiceSettings(all);
        assertThat(premium.points()).containsEntry(COMFORT, 2 * (14 + 16))
                .containsEntry(RELIABILITY, 2 * (12 + 10))
                .containsEntry(ONBOARD_EXPERIENCE, 2 * (8 + 14 + 12))
                .containsEntry(EXTRAS, 2 * (14 + 10 + 12))
                .containsEntry(SAFETY, 2 * (10 + 14))
                .containsEntry(VALUE_FOR_MONEY, -2 * (6 + 7 + 5 + 4 + 8 + 7 + 6 + 5 + 6 + 4 + 5 + 5));
        assertThat(premium.costPerPassenger()).isEqualTo(2 * (1 + 2 + 1 + 1 + 2 + 2 + 1 + 2 + 1 + 1 + 1 + 1));
        assertThat(ServiceSettings.NEUTRAL.points().values()).allMatch(p -> p == 0);
        assertThat(ServiceSettings.NEUTRAL.costPerPassenger()).isZero();
        assertThatThrownBy(() -> new ServiceSettings(Map.of(ServiceId.CLUB, 3)))
                .isInstanceOf(InvariantViolationException.class);
    }

    // --- characteristics with S[c] (S-b) ----------------------------------------------------------------

    @Test
    void withoutAFlightEveryValueIsFiveHundredPlusAPlusS() {
        Map<Characteristic, Integer> s = new ServiceSettings(Map.of(ServiceId.LOUNGES, 2, ServiceId.CREW_RATIO, -1))
                .points();
        CharacteristicValues v = RULE.compute(List.of(), SpendingLevel.NEUTRAL, Map.of(COMFORT, 40), s);
        assertThat(v.of(COMFORT)).isEqualTo(500 + 40 + 28);
        assertThat(v.of(VALUE_FOR_MONEY)).isEqualTo(500 - 14 + 5);
        assertThat(v.of(SAFETY)).isEqualTo(500 - 10);
        assertThat(v.of(EXTRAS)).isEqualTo(500);
    }

    @Test
    void safetyIsFiveHundredPlusSAndNeverTakesResearchPoints() {
        Map<Characteristic, Integer> s = new ServiceSettings(Map.of(ServiceId.CREW_RATIO, 2, ServiceId.SAFETY_AUDITS, 2))
                .points();
        List<FlightSample> flights = List.of(new FlightSample(new Seats(100, 0, 0), 100, 1, 7, null, REFERENCE,
                REFERENCE));
        assertThat(RULE.compute(flights, SpendingLevel.NEUTRAL, Map.of(SAFETY, 300), s).of(SAFETY))
                .isEqualTo(500 + 20 + 28);
        assertThat(RULE.compute(List.of(), SpendingLevel.NEUTRAL, Map.of(SAFETY, 300), Map.of()).of(SAFETY))
                .as("A[SAFETY] is ignored").isEqualTo(500);
        assertThat(RULE.compute(flights, SpendingLevel.NEUTRAL, Map.of(), Map.of(SAFETY, -48)).of(SAFETY))
                .isEqualTo(452);
    }

    @Test
    void servicesAddToTheFormulaAndClampAtZeroAndAThousand() {
        // economy only at the reference fares: VALUE_FOR_MONEY 500, COMFORT 0 (no premium seats), EXTRAS 500
        List<FlightSample> flights = List.of(new FlightSample(new Seats(100, 0, 0), 100, 1, 7, null, REFERENCE,
                REFERENCE));
        Map<Characteristic, Integer> plain = RULE.compute(flights, SpendingLevel.NEUTRAL, Map.of()).values();
        Map<Characteristic, Integer> s = new ServiceSettings(Map.of(ServiceId.SEAT_PITCH, 2, ServiceId.STOPOVERS, -2))
                .points();
        CharacteristicValues v = RULE.compute(flights, SpendingLevel.NEUTRAL, Map.of(), s);
        assertThat(v.of(COMFORT)).isEqualTo(plain.get(COMFORT) + 32);
        assertThat(v.of(EXTRAS)).isEqualTo(plain.get(EXTRAS) - 28);
        assertThat(v.of(VALUE_FOR_MONEY)).isEqualTo(plain.get(VALUE_FOR_MONEY) - 16 + 12);

        assertThat(RULE.compute(flights, SpendingLevel.NEUTRAL, Map.of(), Map.of(COMFORT, -100)).of(COMFORT))
                .as("clamped at 0").isZero();
        assertThat(RULE.compute(flights, SpendingLevel.NEUTRAL, Map.of(EXTRAS, 480), Map.of(EXTRAS, 72)).of(EXTRAS))
                .as("clamped at 1000").isEqualTo(1000);
        assertThat(RULE.compute(List.of(), SpendingLevel.NEUTRAL, Map.of(), Map.of(VALUE_FOR_MONEY, -600))
                .of(VALUE_FOR_MONEY)).isZero();
    }

    @Test
    void theBonusesAreComputedFromTheNewValuesUnchanged() {
        CharacteristicValues v = RULE.compute(List.of(), SpendingLevel.NEUTRAL, Map.of(),
                new ServiceSettings(Map.of(ServiceId.LOUNGES, 2)).points());
        DayEffects withCost = RULE.effects(v, SpendingLevel.NEUTRAL, 4);
        DayEffects without = RULE.effects(v, SpendingLevel.NEUTRAL);
        assertThat(withCost.premiumBp()).isEqualTo(without.premiumBp()).isNotZero();
        assertThat(withCost.servicesCostPerPassenger()).isEqualTo(4);
        assertThat(without.servicesCostPerPassenger()).isZero();
    }

    // --- cost per passenger on a line, floor at 0 (S-b) ------------------------------------------------

    static RouteDayCalculator.RouteDay routeDay(long servicesCostPerPassenger) {
        DayEffects effects = new DayEffects(0, 0, 0, 0, BigDecimal.ZERO.setScale(2), SpendingLevel.NEUTRAL, 3000,
                servicesCostPerPassenger);
        return CALCULATOR.compute(TERMS, REFERENCE,
                List.of(new AircraftFlights(AIRCRAFT, new Seats(100, 0, 0), 100, 800, 1000, 1)), effects);
    }

    @Test
    void aLinesCostsGainPassengersTimesTheServicesCost() {
        // CostAndRouteDayTest: 200 passengers (both legs), costs 9,200 without services
        assertThat(routeDay(0).costs()).isEqualTo(9_200);
        assertThat(routeDay(10).costs()).isEqualTo(9_200 + 200 * 10);
        assertThat(routeDay(-2).costs()).isEqualTo(9_200 - 200 * 2);
        assertThat(routeDay(10).aircraft().get(0).costs()).isEqualByComparingTo("11200");
        assertThat(routeDay(10).revenue()).isEqualTo(routeDay(0).revenue());
    }

    @Test
    void aLinesCostsNeverGoBelowZero() {
        assertThat(routeDay(-45).costs()).as("9,200 − 200 × 45").isEqualTo(200);
        assertThat(routeDay(-46).costs()).as("exactly 0").isZero();
        assertThat(routeDay(-50).costs()).as("−800 floored").isZero();
        assertThat(routeDay(-50).aircraft().get(0).costs()).isEqualByComparingTo("0");
        assertThat(routeDay(-50).profit()).isEqualTo(routeDay(-50).revenue());
    }

    // --- the change rule (S-b): next day, cooldown, locked ±2 ------------------------------------------

    @Test
    void aChangeAppliesFromTheNextGameDay() {
        ServiceSettingChange change = ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), 1,
                Set.of(), TEN_AM, DAY);
        assertThat(change.effectiveFrom()).isEqualTo(LocalDate.parse("2026-12-15"));
        assertThat(change.changedAtGame()).isEqualTo(TEN_AM);
        assertThat(change.setting()).isEqualTo(1);
    }

    @Test
    void aServiceChangesOncePerGameDay() {
        ServiceSettingChange first = ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), 1,
                Set.of(), TEN_AM, DAY);
        Instant justBefore = TEN_AM.plus(DAY).minusSeconds(1);
        assertThatThrownBy(() -> ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.of(first), -1,
                Set.of(), justBefore, DAY))
                .isInstanceOfSatisfying(ServiceChangeCooldownException.class,
                        e -> assertThat(e.changeableAt()).isEqualTo(TEN_AM.plus(DAY)));
        ServiceSettingChange second = ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.of(first), -1,
                Set.of(), TEN_AM.plus(DAY), DAY);
        assertThat(second.effectiveFrom()).isEqualTo(LocalDate.parse("2026-12-16"));
        assertThat(ServiceSettingChange.changeableAt(Optional.of(first), DAY, justBefore)).contains(TEN_AM.plus(DAY));
        assertThat(ServiceSettingChange.changeableAt(Optional.of(first), DAY, TEN_AM.plus(DAY))).isEmpty();
    }

    @Test
    void plusOrMinusTwoNeedsTheMatchingUnlock() {
        assertThatThrownBy(() -> ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), 2, Set.of(),
                TEN_AM, DAY)).isInstanceOf(ServiceSettingLockedException.class);
        assertThatThrownBy(() -> ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), -2,
                Set.of(ServiceSide.PREMIUM), TEN_AM, DAY)).isInstanceOf(ServiceSettingLockedException.class);
        assertThat(ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), 2,
                Set.of(ServiceSide.PREMIUM), TEN_AM, DAY).setting()).isEqualTo(2);
        assertThat(ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), -2,
                Set.of(ServiceSide.BUDGET), TEN_AM, DAY).setting()).isEqualTo(-2);
        assertThat(ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), -1, Set.of(), TEN_AM, DAY)
                .setting()).as("±1 is open").isEqualTo(-1);
    }

    @Test
    void theChecksRunInTheBriefsOrder() {
        ServiceSettingChange recent = ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.empty(), 1,
                Set.of(), TEN_AM, DAY);
        assertThatThrownBy(() -> ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.of(recent), 3,
                Set.of(), TEN_AM, DAY)).isInstanceOf(InvalidServiceSettingException.class);
        assertThatThrownBy(() -> ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.of(recent), 2,
                Set.of(), TEN_AM, DAY)).as("locked before cooldown").isInstanceOf(ServiceSettingLockedException.class);
        assertThatThrownBy(() -> ServiceSettingChange.decide(PLAYER, ServiceId.LOUNGES, Optional.of(recent), 0,
                Set.of(), TEN_AM, DAY)).isInstanceOf(ServiceChangeCooldownException.class);
    }

    @Test
    void sidesOfALockedSetting() {
        assertThat(ServiceSide.of(2)).isEqualTo(ServiceSide.PREMIUM);
        assertThat(ServiceSide.of(-2)).isEqualTo(ServiceSide.BUDGET);
        assertThat(ServiceSide.parseOrNull("LUXURY")).isNull();
        assertThat(ServiceId.parseOrNull("lounges")).isNull();
        assertThat(ServiceId.parseOrNull("LOUNGES")).isEqualTo(ServiceId.LOUNGES);
    }
}
