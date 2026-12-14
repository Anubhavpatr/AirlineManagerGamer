import { formatAmount } from "../../../shared/lib/format";
import { Bank, CreditRating, Judgement, LoanForecast, LoanKind, Rating, RATINGS } from "../api/bankingApi";
import { MIN_PRINCIPAL, parseAmount } from "./loans";

/** Plain rules of the rating card and the market-loan form (round 12, brief M-a, M-b). The server stays the authority. */

/** The rating in words (ours). */
export const RATING_WORDS: Readonly<Record<Rating, string>> = {
  C: "Very weak",
  B: "Weak",
  BB: "Fair",
  BBB: "Sound",
  A: "Strong",
  AA: "Very strong",
  AAA: "Exceptional"
};

export function ratingWord(rating: Rating): string {
  return RATING_WORDS[rating];
}

/** The rating after `rating`, or null at AAA. */
export function nextRating(rating: Rating): Rating | null {
  const i = RATINGS.indexOf(rating);
  return i >= 0 && i < RATINGS.length - 1 ? RATINGS[i + 1]! : null;
}

/** "+4", "−10" (a real minus sign), "0". */
export function signedScore(change: number): string {
  if (change > 0) return `+${change}`;
  if (change < 0) return `−${-change}`;
  return "0";
}

export interface ScoreBar {
  /** 0..1 of the way from `ratingFloor` to `nextRatingAt`; 1 at AAA. */
  position: number;
  text: string;
}

/** The score bar of the rating card, from `ratingFloor` to `nextRatingAt`, with its text alternative. */
export function scoreBar(rating: Pick<CreditRating, "rating" | "score" | "ratingFloor" | "nextRatingAt">): ScoreBar {
  const { score, ratingFloor, nextRatingAt } = rating;
  const next = nextRating(rating.rating);
  if (nextRatingAt === null || next === null) return { position: 1, text: `Score ${score}: the top rating.` };
  const span = nextRatingAt - ratingFloor;
  const position = span <= 0 ? 1 : Math.min(1, Math.max(0, (score - ratingFloor) / span));
  const toGo = Math.max(0, nextRatingAt - score);
  return { position, text: `Score ${score}: ${toGo} point${toGo === 1 ? "" : "s"} to ${next} (at ${nextRatingAt}).` };
}

/** What the markets can still lend: `marketCapacity − marketOutstanding`, never below 0. */
export function capacityLeft(rating: Pick<CreditRating, "marketCapacity" | "marketOutstanding">): number {
  return Math.max(0, rating.marketCapacity - rating.marketOutstanding);
}

/**
 * A judgement in words (M-a, ours): met within 10 % (+4) or 25 % (+2); met but forecast far too low
 * (0, not rewarded); a small (−2), a real (−5) or a large (−10) shortfall; no result that day.
 */
export function judgementWord(judgement: Pick<Judgement, "scoreChange" | "actual">): string {
  if (judgement.actual === null) return "No result that day: counted as a large shortfall";
  const change = judgement.scoreChange;
  if (change >= 4) return "Forecast met closely";
  if (change > 0) return "Forecast met";
  if (change === 0) return "Met, but the forecast was far too low: no reward";
  if (change >= -2) return "Small shortfall";
  if (change >= -5) return "Shortfall";
  return "Large shortfall";
}

/** "up", "down" or "even", for the score change's colour. */
export function scoreTone(change: number): "up" | "down" | "even" {
  return change > 0 ? "up" : change < 0 ? "down" : "even";
}

/** Parses a forecast typed by the player: a whole amount, negative allowed; null otherwise. */
export function parseForecast(text: string): number | null {
  const trimmed = text.trim();
  if (trimmed === "" || !/^[-−]?\d+$/.test(trimmed)) return null;
  const n = Number(trimmed.replace("−", "-"));
  return Number.isSafeInteger(n) ? n : null;
}

export interface MarketLoanContext {
  defaulted: boolean;
  /** A market loan's forecast is not judged yet (`rating.pending`). */
  forecastPending: boolean;
  /** What the markets can still lend, or null when the rating is not known. */
  capacityLeft: number | null;
}

/** Why the market-loan form cannot be sent, or null. The bank's express maximum does not apply (M-a). */
export function marketLoanDraftError(
  principalText: string,
  termWeeks: number | null,
  bank: Pick<Bank, "unlocked" | "termsWeeks"> | null,
  forecastText: string,
  context: MarketLoanContext
): string | null {
  if (context.defaulted) return "A loan is in default. Repay it before taking a new one.";
  if (context.forecastPending) return "Your last market loan's forecast has not been judged yet.";
  if (context.capacityLeft !== null && context.capacityLeft < MIN_PRINCIPAL) return "Your rating leaves no room to borrow on the markets now.";
  if (!bank) return "Choose a bank.";
  if (!bank.unlocked) return "This bank is locked.";
  if (principalText.trim() === "") return "Enter the amount to borrow.";
  const principal = parseAmount(principalText);
  if (principal === null) return "Enter a whole amount of cash.";
  if (principal < MIN_PRINCIPAL) return `Borrow at least ${formatAmount(MIN_PRINCIPAL)} cash.`;
  if (context.capacityLeft !== null && principal > context.capacityLeft) return `Your rating lets you borrow at most ${formatAmount(context.capacityLeft)} cash more on the markets.`;
  if (termWeeks === null || !bank.termsWeeks.includes(termWeeks)) return "Choose one of the bank's terms.";
  if (parseForecast(forecastText) === null) return "Enter your forecast as a whole amount of cash (it may be negative).";
  return null;
}

export const LOAN_KIND_LABELS: Readonly<Record<LoanKind, string>> = { EXPRESS: "Express loan", MARKET: "Market loan" };

/** A loan's kind; missing (an older backend) means EXPRESS. */
export function loanKindOf(kind: LoanKind | null | undefined): LoanKind {
  return kind ?? "EXPRESS";
}

/** A market loan's forecast in words: waiting for its day, or judged. */
export function loanForecastText(forecast: LoanForecast): string {
  const head = `Forecast for ${forecast.forecastGameDay}: ${formatAmount(forecast.forecast)} cash`;
  if (forecast.scoreChange === null || forecast.scoreChange === undefined) return `${head}, judged on that day.`;
  const actual = forecast.actual ?? null;
  const word = judgementWord({ scoreChange: forecast.scoreChange, actual });
  const actualText = actual === null ? "no result" : `actual ${formatAmount(actual)} cash`;
  return `${head}; ${actualText}. ${word} (${signedScore(forecast.scoreChange)}).`;
}
