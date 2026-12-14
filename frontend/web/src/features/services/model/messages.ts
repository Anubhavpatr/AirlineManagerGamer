import { ApiError } from "../../../shared/api/ApiError";
import { SERVICES_ERRORS, ServicesErrorCode } from "../api/servicesApi";

/** Player-facing words for each stable services error code. Unknown codes fall back to the server's detail. */
export const SERVICES_ERROR_MESSAGES: Readonly<Record<ServicesErrorCode, string>> = {
  [SERVICES_ERRORS.unknownService]: "This service does not exist any more. The page has been refreshed.",
  [SERVICES_ERRORS.invalidSetting]: "Pick one of the five settings, from −2 to +2.",
  [SERVICES_ERRORS.settingLocked]: "This setting is locked. Finish its research first.",
  [SERVICES_ERRORS.changeCooldown]: "This service was changed recently. Wait until the next change is possible."
};

const OTHER_MESSAGES: Readonly<Record<string, string>> = {
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return (SERVICES_ERROR_MESSAGES as Record<string, string>)[error.code] ?? OTHER_MESSAGES[error.code] ?? error.detail;
}

/** The 409's `changeableAt` when the server sent one (ProblemDetail property), else null. */
export function cooldownFrom(error: ApiError): string | null {
  if (error.code !== SERVICES_ERRORS.changeCooldown) return null;
  const at = error.properties.changeableAt;
  return typeof at === "string" ? at : null;
}
