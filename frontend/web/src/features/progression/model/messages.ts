import { ApiError } from "../../../shared/api/ApiError";
import { PROGRESSION_ERRORS } from "../api/progressionApi";

/** Player-facing words for each stable error code. Unknown codes fall back to the server's detail. */
const ERROR_MESSAGES: Record<string, string> = {
  [PROGRESSION_ERRORS.pointsUnavailable]: "You do not have that many unallocated research points.",
  [PROGRESSION_ERRORS.characteristicCap]: "That would take this characteristic above its cap of 300 research points.",
  [PROGRESSION_ERRORS.invalidPoints]: "Points go in steps of 10, and at least 10.",
  [PROGRESSION_ERRORS.invalidCharacteristic]: "Research points cannot go to this characteristic.",
  [PROGRESSION_ERRORS.invalidTier]: "That tier does not exist.",
  [PROGRESSION_ERRORS.invalidPage]: "That page of the ranking does not exist.",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return ERROR_MESSAGES[error.code] ?? error.detail;
}
