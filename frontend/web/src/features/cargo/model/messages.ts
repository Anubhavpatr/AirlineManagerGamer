import { ApiError } from "../../../shared/api/ApiError";
import { CARGO_ERRORS, CargoDayStatus, CargoErrorCode } from "../api/cargoApi";

/** Player-facing words for each stable cargo error code. Unknown codes fall back to the server's detail. */
export const CARGO_ERROR_MESSAGES: Readonly<Record<CargoErrorCode, string>> = {
  [CARGO_ERRORS.notUnlocked]: "Cargo is not unlocked yet. Finish the cargo option in Research first.",
  [CARGO_ERRORS.routeNotFound]: "This route has no cargo market any more. The page has been refreshed.",
  [CARGO_ERRORS.rateOutOfRange]: "The rate is outside the allowed range: between half and twice the reference rate.",
  [CARGO_ERRORS.rateChangeCooldown]: "The cargo rate of this route was changed recently. Wait until the next change is possible.",
  [CARGO_ERRORS.unknownService]: "This cargo service does not exist any more. The page has been refreshed.",
  [CARGO_ERRORS.invalidSetting]: "Pick one of the five settings, from −2 to +2.",
  [CARGO_ERRORS.settingLocked]: "This setting is locked. Finish its cargo research first.",
  [CARGO_ERRORS.serviceChangeCooldown]: "This cargo service was changed recently. Wait until the next change is possible.",
  [CARGO_ERRORS.invalidDays]: "Cargo results can be shown for 1 to 14 game days."
};

const OTHER_MESSAGES: Readonly<Record<string, string>> = {
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return (CARGO_ERROR_MESSAGES as Record<string, string>)[error.code] ?? OTHER_MESSAGES[error.code] ?? error.detail;
}

/** The `changeableAt` of either cooldown 409 (ProblemDetail property) when the server sent one, else null. */
export function cooldownFrom(error: ApiError): string | null {
  if (error.code !== CARGO_ERRORS.rateChangeCooldown && error.code !== CARGO_ERRORS.serviceChangeCooldown) return null;
  const at = error.properties.changeableAt;
  return typeof at === "string" ? at : null;
}

/** The three statuses of a cargo day in words (C-d). */
export const CARGO_DAY_STATUS_LABELS: Readonly<Record<CargoDayStatus, string>> = {
  PENDING: "Being paid",
  SETTLED: "Settled",
  UNPAID: "Unpaid"
};
