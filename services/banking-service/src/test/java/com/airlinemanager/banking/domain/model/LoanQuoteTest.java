package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.exception.InvalidAmountException;
import com.airlinemanager.banking.domain.exception.InvalidTermException;
import org.junit.jupiter.api.Test;

import static com.airlinemanager.banking.domain.model.BankFixtures.ATLAS;
import static com.airlinemanager.banking.domain.model.BankFixtures.MINIBANK;
import static com.airlinemanager.banking.domain.model.BankFixtures.NORTHLINE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoanQuoteTest {

    @Test
    void quoteArithmeticWithRounding() {
        // 1000 bp + (8 - 4) × 20 bp = 1080 bp; charges = floor(100,000 × 1080 × 8 / 520,000) = floor(1661.5…)
        LoanQuote q = LoanQuote.of(MINIBANK, 1000, 100_000, 8);
        assertThat(q.annualRateBp()).isEqualTo(1080);
        assertThat(q.charges()).isEqualTo(1661);
        assertThat(q.total()).isEqualTo(101_661);
        assertThat(q.weeklyPayment()).isEqualTo(12_708); // ceil(12,707.625)
    }

    @Test
    void noSurchargeUpToFourWeeks() {
        LoanQuote q = LoanQuote.of(MINIBANK, 900, 52_000, 4);
        assertThat(q.annualRateBp()).isEqualTo(900);
        assertThat(q.charges()).isEqualTo(360); // 52,000 × 900 × 4 / 520,000 exactly
        assertThat(q.weeklyPayment()).isEqualTo(13_090);
    }

    @Test
    void surchargeIsTwentyBasisPointsPerWeekBeyondFour() {
        assertThat(LoanQuote.loanRateBp(NORTHLINE, 500, 52)).isEqualTo(500 + 48 * 20);
        assertThat(LoanQuote.loanRateBp(NORTHLINE, 600, 12)).isEqualTo(600 + 8 * 20);
    }

    @Test
    void surchargeIsCappedAtTheBanksMaximumPlusFourHundred() {
        // 400 + 100 × 20 = 2400 → cap 800 + 400
        assertThat(LoanQuote.loanRateBp(ATLAS, 400, 104)).isEqualTo(1200);
        assertThat(LoanQuote.of(ATLAS, 400, 1_000_000, 104).annualRateBp()).isEqualTo(1200);
        assertThat(LoanQuote.loanRateBp(NORTHLINE, 1100, 52)).isEqualTo(1500);
    }

    @Test
    void chargesRoundDown() {
        assertThat(LoanQuote.charges(10_000, 801, 4)).isEqualTo(61); // 61.615…
        assertThat(LoanQuote.charges(10_000, 1, 1)).isZero();
    }

    @Test
    void refusesTermsTheBankDoesNotOffer() {
        assertThatThrownBy(() -> LoanQuote.of(MINIBANK, 1000, 100_000, 26))
                .isInstanceOf(InvalidTermException.class)
                .hasFieldOrPropertyWithValue("code", "banking.invalid_term");
    }

    @Test
    void refusesLessThanTheMinimumPrincipal() {
        assertThatThrownBy(() -> LoanQuote.of(MINIBANK, 1000, 9_999, 4))
                .isInstanceOf(InvalidAmountException.class)
                .hasFieldOrPropertyWithValue("code", "banking.invalid_amount");
        assertThat(LoanQuote.of(MINIBANK, 1000, 10_000, 4).principal()).isEqualTo(10_000);
    }
}
