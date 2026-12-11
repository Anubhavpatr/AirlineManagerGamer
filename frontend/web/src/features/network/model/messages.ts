import { ApiError } from "../../../shared/api/ApiError";
import { CancelReason, NETWORK_ERRORS, RouteStatus } from "../api/networkApi";

/** Player-facing words for each stable error code. Unknown codes fall back to the server's detail. */
const ERROR_MESSAGES: Record<string, string> = {
  [NETWORK_ERRORS.sameAirport]: "Origin and destination must be two different airports.",
  [NETWORK_ERRORS.airportNotFound]: "One of these airports is not part of the game world. Pick it again from the list.",
  [NETWORK_ERRORS.routeExists]: "You already fly, or have requested, a route between these two airports.",
  [NETWORK_ERRORS.routeNotActive]: "Only active routes can be closed. This route has changed, so the list was refreshed.",
  [NETWORK_ERRORS.routeNotFound]: "This route no longer exists.",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return ERROR_MESSAGES[error.code] ?? error.detail;
}

const CANCEL_REASONS: Record<CancelReason, string> = {
  "wallet.insufficient_funds": "Not enough cash to pay the opening cost.",
  "network.payment_timeout": "The payment was not confirmed in time."
};

/** A cancelled route's reason in plain words; unknown or missing reasons get a generic sentence. */
export function cancelReasonText(reason: string | null): string {
  return (reason && CANCEL_REASONS[reason as CancelReason]) || "The request was cancelled.";
}

export const STATUS_LABELS: Record<RouteStatus, string> = {
  PENDING_PAYMENT: "Awaiting payment",
  ACTIVE: "Active",
  CANCELLED: "Cancelled",
  CLOSED: "Closed"
};

/** A route stops changing on its own once the wallet has answered. */
export function isSettled(status: RouteStatus): boolean {
  return status !== "PENDING_PAYMENT";
}
