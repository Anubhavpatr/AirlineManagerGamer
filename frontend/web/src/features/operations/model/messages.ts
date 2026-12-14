import { ApiError } from "../../../shared/api/ApiError";
import { OPERATIONS_ERRORS, ResultStatus, StudyKind, StudyStatus } from "../api/operationsApi";

/** Player-facing words for each stable error code. Unknown codes fall back to the server's detail. */
const ERROR_MESSAGES: Record<string, string> = {
  [OPERATIONS_ERRORS.fareOutOfRange]: "A fare is outside the allowed range: between half and twice the reference fare.",
  [OPERATIONS_ERRORS.fareChangeCooldown]: "The fares were changed recently. Wait until the next change is possible.",
  [OPERATIONS_ERRORS.routeMarketNotFound]: "This route has no market yet. It may still be opening: try again in a moment.",
  [OPERATIONS_ERRORS.routeClosed]: "This route is closed: its fares can no longer change.",
  [OPERATIONS_ERRORS.studyNotFound]: "This study could not be found.",
  [OPERATIONS_ERRORS.spendingChangeCooldown]: "The spending level was changed recently. Wait until the next game day.",
  [OPERATIONS_ERRORS.spendingOutOfRange]: "The spending level must be between −500 and +500.",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return ERROR_MESSAGES[error.code] ?? error.detail;
}

export const STUDY_KIND_LABELS: Record<StudyKind, string> = { AUDIT: "Audit", SIMULATION: "Simulation" };

export const STUDY_STATUS_LABELS: Record<StudyStatus, string> = {
  PENDING_PAYMENT: "Awaiting payment",
  COMPLETED: "Completed",
  CANCELLED: "Cancelled"
};

/** A study stops changing on its own once the wallet has answered. */
export function isStudySettled(status: StudyStatus): boolean {
  return status !== "PENDING_PAYMENT";
}

/** A cancelled study's reason in plain words. */
export function studyCancelText(reason: string | null | undefined): string {
  switch (reason) {
    case "wallet.insufficient_funds":
      return "Not enough cash to pay the fee.";
    case "operations.payment_timeout":
    case "network.payment_timeout":
      return "The payment was not confirmed in time.";
    default:
      return "The study was cancelled. No fee was kept.";
  }
}

export const RESULT_STATUS_LABELS: Record<ResultStatus, string> = {
  SETTLED: "Settled",
  UNPAID: "Unpaid",
  PENDING: "Pending",
  PENDING_PAYMENT: "Pending"
};

/** "today", "1 game day ago", "3 game days ago". */
export function ageText(ageGameDays: number): string {
  if (ageGameDays <= 0) return "taken today (game time)";
  return ageGameDays === 1 ? "taken 1 game day ago" : `taken ${ageGameDays} game days ago`;
}
