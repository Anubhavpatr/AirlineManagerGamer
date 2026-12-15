import { ApiError } from "../../../shared/api/ApiError";
import { formatAmount } from "../../../shared/lib/format";
import { BANKING_ERRORS } from "../api/bankingApi";

/** Player-facing words for each stable banking error code. Unknown codes fall back to the server's detail. */
export const BANKING_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  [BANKING_ERRORS.bankLocked]: "This bank is locked. Finish its research first.",
  [BANKING_ERRORS.amountOverLimit]: "This bank will not lend that much: it is over what you can still borrow there.",
  [BANKING_ERRORS.invalidTerm]: "This bank does not offer that term. Pick one of its terms.",
  [BANKING_ERRORS.invalidAmount]: "This amount cannot be borrowed or repaid. Check the minimum and what you owe.",
  [BANKING_ERRORS.defaulted]: "A loan is in default. Repay it before taking a new one.",
  [BANKING_ERRORS.paymentPending]: "A payment on this loan is still being processed. Try again once it has settled.",
  [BANKING_ERRORS.loanNotFound]: "This loan could not be found.",
  [BANKING_ERRORS.loanNotActive]: "Only an active loan can be extended. This one is being paid out, repaid or in default.",
  [BANKING_ERRORS.bankNotFound]: "This bank does not exist. Pick one of the banks above.",
  [BANKING_ERRORS.invalidForecast]: "Enter your forecast as a whole amount of cash (it may be negative).",
  [BANKING_ERRORS.forecastPending]: "Your last market loan's forecast has not been judged yet. Take a new market loan once its day has passed.",
  [BANKING_ERRORS.marketCapacityExceeded]: "This is more than your rating lets you borrow on the markets.",
  [BANKING_ERRORS.noResultsYet]: "The markets need a structural profit of the last 7 game days to lend. Fly for a day first.",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

/** The 409 `banking.market_capacity_exceeded` carries `capacity` and `outstanding` (ProblemDetail properties), or null. */
export function capacityFrom(error: ApiError): { capacity: number; outstanding: number } | null {
  if (error.code !== BANKING_ERRORS.marketCapacityExceeded) return null;
  const { capacity, outstanding } = error.properties;
  return typeof capacity === "number" && typeof outstanding === "number" ? { capacity, outstanding } : null;
}

export function errorMessage(error: ApiError): string {
  const limits = capacityFrom(error);
  if (limits) {
    const left = Math.max(0, limits.capacity - limits.outstanding);
    return `This is more than your rating lets you borrow on the markets: capacity ${formatAmount(limits.capacity)} cash, ${formatAmount(limits.outstanding)} already borrowed, ${formatAmount(left)} left.`;
  }
  return BANKING_ERROR_MESSAGES[error.code] ?? error.detail;
}

/** Words for the errors of an extension (brief B2): `banking.invalid_term` there means the weeks are out of range. */
export const EXTEND_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  [BANKING_ERRORS.invalidTerm]: "The loan cannot be extended by that much: extend by at least 1 week and no longer than the bank's longest term.",
  [BANKING_ERRORS.paymentPending]: "A payment on this loan is still being processed. Extend it once the payment has settled."
};

export function extendErrorMessage(error: ApiError): string {
  return EXTEND_ERROR_MESSAGES[error.code] ?? errorMessage(error);
}
