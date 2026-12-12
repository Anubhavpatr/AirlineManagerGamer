import { ApiError } from "../../../shared/api/ApiError";
import { RESEARCH_ERRORS } from "../api/researchApi";

/** Player-facing words for each stable research error code. Unknown codes fall back to the server's detail. */
export const RESEARCH_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  [RESEARCH_ERRORS.notFound]: "This research does not exist.",
  [RESEARCH_ERRORS.locked]: "This research is locked: finish its prerequisites first.",
  [RESEARCH_ERRORS.alreadyDone]: "You have already finished this research.",
  [RESEARCH_ERRORS.busy]: "Another research is already running. Wait until it is done to start the next one.",
  [RESEARCH_ERRORS.labAmountOutOfRange]: "This amount is outside today's Lab range. Check the minimum and maximum.",
  [RESEARCH_ERRORS.labLimit]: "You already converted research dollars today. The Lab opens again tomorrow (game time).",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return RESEARCH_ERROR_MESSAGES[error.code] ?? error.detail;
}

/** A cancelled conversion's reason in plain words. */
export function conversionCancelText(reason: string | null | undefined): string {
  switch (reason) {
    case "wallet.insufficient_funds":
      return "Not enough research dollars. Nothing was converted.";
    case "research.payment_timeout":
      return "The payment was not confirmed in time. Nothing was converted.";
    default:
      return "The conversion was cancelled. Nothing was converted.";
  }
}
