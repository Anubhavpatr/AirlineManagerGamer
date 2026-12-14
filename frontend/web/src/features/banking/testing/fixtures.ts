import { Bank, CreditRating, Loan, MarketQuote } from "../api/bankingApi";

/** Test data for the banking tests only. */
export function bank(overrides: Partial<Bank> = {}): Bank {
  return {
    bankId: "MINIBANK",
    name: "Minibank",
    unlocked: true,
    unlockResearchId: null,
    maxOutstanding: 2_000_000,
    availableToBorrow: 1_500_000,
    termsWeeks: [4, 8, 12],
    rate: { currentBp: 1200, minBp: 800, maxBp: 1600, last7DaysBp: [1000, 1050, 1100, 1150, 1180, 1190, 1200] },
    ...overrides
  };
}

export const lockedBank = (overrides: Partial<Bank> = {}) =>
  bank({
    bankId: "HARBOUR",
    name: "Harbour Bank",
    unlocked: false,
    unlockResearchId: "GEN-BANK-1",
    maxOutstanding: 8_000_000,
    availableToBorrow: 0,
    termsWeeks: [4, 8, 12, 26],
    rate: { currentBp: 900, minBp: 600, maxBp: 1300, last7DaysBp: [900, 900, 900, 900, 900, 900, 900] },
    ...overrides
  });

export function loan(overrides: Partial<Loan> = {}): Loan {
  return {
    loanId: "l-1",
    bankId: "MINIBANK",
    status: "ACTIVE",
    principal: 1_000_000,
    annualRateBp: 1200,
    charges: 9_230,
    total: 1_009_230,
    weeklyPayment: 252_308,
    termWeeks: 4,
    remaining: 1_009_230,
    weeksLeft: 4,
    consecutiveMisses: 0,
    paymentPending: false,
    ...overrides
  };
}

/** Round 12: a BB player with no market loan yet (score 25, capacity 500,000). */
export function creditRating(overrides: Partial<CreditRating> = {}): CreditRating {
  return {
    rating: "BB",
    score: 25,
    ratingFloor: 20,
    nextRatingAt: 30,
    marketCapacity: 500_000,
    marketOutstanding: 0,
    pending: null,
    judgements: [],
    ...overrides
  };
}

export function marketQuote(overrides: Partial<MarketQuote> = {}): MarketQuote {
  return {
    bankId: "MINIBANK",
    principal: 100_000,
    termWeeks: 4,
    annualRateBp: 1300,
    ratingAdjustmentBp: 100,
    charges: 1_000,
    total: 101_000,
    weeklyPayment: 25_250,
    rating: "BB",
    forecastGameDay: "2066-12-23",
    ...overrides
  };
}
