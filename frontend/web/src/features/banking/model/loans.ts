import { formatAmount } from "../../../shared/lib/format";
import { Bank, Loan, LoanStatus } from "../api/bankingApi";

/** The smallest loan (brief section B, limits). */
export const MIN_PRINCIPAL = 10_000;

/** Parses a whole positive amount typed by the player, or null. */
export function parseAmount(text: string): number | null {
  if (text.trim() === "") return null;
  const n = Number(text);
  return Number.isInteger(n) && n > 0 ? n : null;
}

/**
 * Why the loan form cannot be sent, or null. The server stays the authority (every banking.* code
 * is still mapped); this only keeps obviously wrong requests and quotes from being sent.
 */
export function loanDraftError(principalText: string, termWeeks: number | null, bank: Pick<Bank, "unlocked" | "availableToBorrow" | "termsWeeks">, defaulted: boolean): string | null {
  if (defaulted) return "A loan is in default. Repay it before taking a new one.";
  if (!bank.unlocked) return "This bank is locked.";
  if (principalText.trim() === "") return "Enter the amount to borrow.";
  const principal = parseAmount(principalText);
  if (principal === null) return "Enter a whole amount of cash.";
  if (principal < MIN_PRINCIPAL) return `Borrow at least ${formatAmount(MIN_PRINCIPAL)} cash.`;
  if (principal > bank.availableToBorrow) return `This bank lends you at most ${formatAmount(bank.availableToBorrow)} cash now.`;
  if (termWeeks === null || !bank.termsWeeks.includes(termWeeks)) return "Choose one of the bank's terms.";
  return null;
}

/** What is still owed: `remaining`, or null when the backend has not sent it. */
export function remainingOf(loan: Pick<Loan, "remaining">): number | null {
  return loan.remaining ?? null;
}

/**
 * The weekly payment after shortening by `weeks`, the backend's rule (brief section B):
 * `ceil(remaining / (weeksLeft − weeks))`, the rate unchanged. Null when it cannot be shortened by
 * that much (at least one week must stay) or the figures are unknown.
 */
export function shortenedWeeklyPayment(remaining: number | null, weeksLeft: number | null, weeks: number): number | null {
  if (remaining === null || weeksLeft === null || !Number.isInteger(weeks) || weeks < 1) return null;
  const left = weeksLeft - weeks;
  if (left < 1) return null;
  return Math.ceil(remaining / left);
}

/** Most weeks a loan can be shortened by (one week must stay). */
export function maxShortenWeeks(weeksLeft: number | null): number {
  return weeksLeft === null ? 0 : Math.max(0, weeksLeft - 1);
}

/** The weekly payment after a partial repayment of `amount`: `ceil((remaining − amount) / weeksLeft)`. */
export function weeklyPaymentAfterRepayment(remaining: number | null, weeksLeft: number | null, amount: number): number | null {
  if (remaining === null || weeksLeft === null || weeksLeft < 1 || amount <= 0 || amount > remaining) return null;
  return Math.ceil((remaining - amount) / weeksLeft);
}

/** Why a partial repayment cannot be sent, or null. */
export function repaymentDraftError(text: string, remaining: number | null, cash: number | null): string | null {
  if (text.trim() === "") return "Enter the amount to repay.";
  const amount = parseAmount(text);
  if (amount === null) return "Enter a whole amount of cash.";
  if (remaining !== null && amount > remaining) return `You owe ${formatAmount(remaining)} cash on this loan.`;
  if (cash !== null && amount > cash) return `You have ${formatAmount(cash)} cash.`;
  return null;
}

export const LOAN_STATUS_LABELS: Readonly<Record<LoanStatus, string>> = {
  PENDING_DISBURSEMENT: "Being paid out",
  ACTIVE: "Active",
  CLOSED: "Repaid",
  DEFAULTED: "In default"
};

/** A loan the player can still act on (repay, shorten). */
export function isLoanOpen(status: LoanStatus): boolean {
  return status === "ACTIVE" || status === "DEFAULTED";
}

export const INSTALLMENT_STATUS_LABELS: Readonly<Record<string, string>> = { PAID: "Paid", MISSED: "Missed", PENDING: "Pending", DUE: "Due" };

export function installmentStatusText(status: string): string {
  return INSTALLMENT_STATUS_LABELS[status] ?? status.charAt(0) + status.slice(1).toLowerCase();
}

/** What a repayment poll waits for: the loan as it was when the repayment was accepted. */
export interface RepaymentWait {
  remaining: number | null;
}

/**
 * The stop condition of a loan's poll (decision 9):
 * - a new loan waits for its disbursement: settled once it is no longer PENDING_DISBURSEMENT;
 * - a repayment waits for the wallet: settled once `paymentPending` is false, or, when the backend
 *   does not send that flag, once `remaining` differs from before or the loan is CLOSED.
 */
export function isLoanSettled(loan: Pick<Loan, "status" | "remaining" | "paymentPending">, wait: RepaymentWait | undefined): boolean {
  if (loan.status === "PENDING_DISBURSEMENT") return false;
  if (!wait) return true;
  if (loan.status === "CLOSED") return true;
  if (typeof loan.paymentPending === "boolean") return !loan.paymentPending;
  return (loan.remaining ?? null) !== wait.remaining;
}

export function hasDefaulted(loans: ReadonlyArray<Pick<Loan, "status">>): boolean {
  return loans.some((l) => l.status === "DEFAULTED");
}
