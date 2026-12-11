import { ApiError } from "../../../shared/api/ApiError";
import { AuditStatus, CancelReason, HubStatus, NETWORK_ERRORS, RouteStatus } from "../api/networkApi";
import { WORLD_ERRORS } from "../api/worldApi";

/** Player-facing words for each stable error code. Unknown codes fall back to the server's detail. */
const ERROR_MESSAGES: Record<string, string> = {
  [NETWORK_ERRORS.sameAirport]: "Origin and destination must be two different airports.",
  [NETWORK_ERRORS.airportNotFound]: "One of these airports is not part of the game world. Pick it again from the list.",
  [NETWORK_ERRORS.routeExists]: "You already fly, or have requested, a route between these two airports.",
  [NETWORK_ERRORS.routeNotActive]: "Only active routes can be closed. This route has changed, so the list was refreshed.",
  [NETWORK_ERRORS.routeNotFound]: "This route no longer exists.",
  [NETWORK_ERRORS.hubRequired]: "Routes start at one of your hubs. This airport is not an active hub of yours.",
  [NETWORK_ERRORS.tooClose]: "These airports are less than 100 km apart. Pick a destination further away.",
  [NETWORK_ERRORS.hubExists]: "You already have a hub at this airport.",
  [NETWORK_ERRORS.hubNotFound]: "This hub is not one of yours any more.",
  [NETWORK_ERRORS.auditNotFound]: "This audit could not be found.",
  [WORLD_ERRORS.continentNotFound]: "This continent is not part of the game world.",
  [WORLD_ERRORS.countryNotFound]: "This country is not part of the game world.",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return ERROR_MESSAGES[error.code] ?? error.detail;
}

/** What a cancelled request was paying for. */
export type PaidFor = "route" | "hub" | "audit";

const PAID_WORDS: Record<PaidFor, string> = { route: "the opening cost", hub: "the hub price", audit: "the audit fee" };

/** A cancelled request's reason in plain words; unknown or missing reasons get a generic sentence. */
export function cancelReasonText(reason: string | null, paidFor: PaidFor = "route"): string {
  switch (reason as CancelReason | null) {
    case "wallet.insufficient_funds":
      return `Not enough cash to pay ${PAID_WORDS[paidFor]}.`;
    case "network.payment_timeout":
      return "The payment was not confirmed in time.";
    default:
      return "The request was cancelled.";
  }
}

export const STATUS_LABELS: Record<RouteStatus, string> = {
  PENDING_PAYMENT: "Awaiting payment",
  ACTIVE: "Active",
  CANCELLED: "Cancelled",
  CLOSED: "Closed"
};

export const HUB_STATUS_LABELS: Record<HubStatus, string> = {
  PENDING_PAYMENT: "Awaiting payment",
  ACTIVE: "Active",
  CANCELLED: "Cancelled"
};

export const AUDIT_STATUS_LABELS: Record<AuditStatus, string> = {
  PENDING_PAYMENT: "Awaiting payment",
  COMPLETED: "Completed",
  CANCELLED: "Cancelled"
};

/** A route stops changing on its own once the wallet has answered. */
export function isSettled(status: RouteStatus): boolean {
  return status !== "PENDING_PAYMENT";
}
