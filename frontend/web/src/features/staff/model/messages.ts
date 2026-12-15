import { ApiError } from "../../../shared/api/ApiError";
import { STAFF_ERRORS } from "../api/staffApi";

/** Player-facing words for each stable staff error code. Unknown codes fall back to the server's detail. */
export const STAFF_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  [STAFF_ERRORS.invalidWorkers]: "Enter a whole number of workers, at least 1.",
  [STAFF_ERRORS.notEnoughAgencyWorkers]: "You do not have that many agency workers any more. The numbers have been refreshed.",
  [STAFF_ERRORS.hiringPending]: "A hiring is already being paid. Wait until it has settled, then try again.",
  [STAFF_ERRORS.notEnoughIdleWorkers]: "You do not have that many idle workers. The numbers have been refreshed.",
  [STAFF_ERRORS.hiringNotFound]: "This hiring could not be found.",
  [STAFF_ERRORS.invalidArea]: "Choose one of the four training areas.",
  [STAFF_ERRORS.invalidTrainingStep]: "Choose a training step: entry level, professional or manager.",
  [STAFF_ERRORS.notEnoughTrainableWorkers]: "You do not have that many workers who can take this training. The numbers have been refreshed.",
  [STAFF_ERRORS.trainingPending]: "A training is already being paid. Wait until it has settled, then try again.",
  [STAFF_ERRORS.trainingNotFound]: "This training could not be found.",
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return STAFF_ERROR_MESSAGES[error.code] ?? error.detail;
}
