import { ApiError } from "../../../shared/api/ApiError";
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
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return BANKING_ERROR_MESSAGES[error.code] ?? error.detail;
}
