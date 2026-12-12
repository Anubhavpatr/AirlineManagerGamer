package com.airlinemanager.banking.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DailyRatesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 14);

    @Test
    void ratesStayWithinEachBanksBoundsOverYears() {
        for (Bank bank : BankFixtures.ALL) {
            for (int d = 0; d < 3_000; d++) {
                int rate = DailyRates.rateBp(bank, DAY.plusDays(d));
                assertThat(rate).as("%s day %d", bank.id(), d).isBetween(bank.minRateBp(), bank.maxRateBp());
            }
        }
    }

    @Test
    void ratesReachMostOfTheRange() {
        Bank bank = BankFixtures.MINIBANK;
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int d = 0; d < 3_000; d++) {
            int rate = DailyRates.rateBp(bank, DAY.plusDays(d));
            min = Math.min(min, rate);
            max = Math.max(max, rate);
        }
        assertThat(min).isLessThan(1000);
        assertThat(max).isGreaterThan(1400);
    }

    @Test
    void hashIsDeterministicAndInRange() {
        for (int d = 0; d < 500; d++) {
            int h = DailyRates.hash(BankFixtures.ATLAS.id(), DAY.plusDays(d));
            assertThat(h).isBetween(0, DailyRates.HASH_RANGE).isEqualTo(DailyRates.hash(BankFixtures.ATLAS.id(),
                    DAY.plusDays(d)));
        }
        assertThat(DailyRates.hash(BankFixtures.ATLAS.id(), DAY)).isNotEqualTo(DailyRates.hash(BankFixtures.SUMMIT.id(),
                DAY));
    }

    @Test
    void rateIsTheMinimumPlusTheSpreadTimesTheThreeDayAverage() {
        Bank bank = BankFixtures.HARBOUR;
        long sum = (long) DailyRates.hash(bank.id(), DAY.minusDays(1)) + DailyRates.hash(bank.id(), DAY)
                + DailyRates.hash(bank.id(), DAY.plusDays(1));
        int expected = (int) (600 + 700 * sum / 30_000);
        assertThat(DailyRates.rateBp(bank, DAY)).isEqualTo(expected);
    }

    @Test
    void neighbouringDaysMoveSmoothly() {
        Bank bank = BankFixtures.MINIBANK;
        for (int d = 0; d < 1_000; d++) {
            int today = DailyRates.rateBp(bank, DAY.plusDays(d));
            int tomorrow = DailyRates.rateBp(bank, DAY.plusDays(d + 1));
            // two of the three hashes are shared, so one day moves at most a third of the spread (plus rounding)
            assertThat(Math.abs(tomorrow - today)).isLessThanOrEqualTo(800 / 3 + 1);
        }
    }

    @Test
    void historyIsSevenDaysOldestFirstEndingToday() {
        Bank bank = BankFixtures.NORTHLINE;
        List<Integer> history = DailyRates.lastDays(bank, DAY);
        assertThat(history).hasSize(7);
        assertThat(history.get(6)).isEqualTo(DailyRates.rateBp(bank, DAY));
        assertThat(history.get(0)).isEqualTo(DailyRates.rateBp(bank, DAY.minusDays(6)));
        assertThat(DailyRates.lastDays(bank, DAY.plusDays(1)).subList(0, 6)).isEqualTo(history.subList(1, 7));
    }
}
