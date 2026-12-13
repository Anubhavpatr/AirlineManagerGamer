/**
 * An HTTP error from the API, carrying the stable `code` of the server's ProblemDetail and, in
 * `properties`, its other members (e.g. `changeableAt` of a cooldown; round 9, ADR 0032). Read a
 * property with a type guard: the server may not send it.
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    readonly detail: string,
    readonly properties: Readonly<Record<string, unknown>> = {}
  ) {
    super(detail);
    this.name = "ApiError";
  }
}

/** Code of a 2xx answer whose body does not match the contract (see ApiContractError). */
export const UNEXPECTED_RESPONSE = "client.unexpected_response";

/** The one message the player sees for a contract mismatch; the details go to the console. */
export const UNEXPECTED_RESPONSE_MESSAGE = "The server sent an unexpected response. Please try again later.";

/**
 * A successful answer whose body failed the zod schema of its endpoint (frontend and backend
 * disagree on the contract). It is an ApiError, so every screen shows it like any other error,
 * with a generic message; it is never retried, and no screen ever sees half-parsed data.
 */
export class ApiContractError extends ApiError {
  constructor(
    status: number,
    readonly endpoint: string,
    readonly issues: string
  ) {
    super(status, UNEXPECTED_RESPONSE, UNEXPECTED_RESPONSE_MESSAGE);
    this.name = "ApiContractError";
  }
}

export function isApiError(error: unknown, code?: string): error is ApiError {
  return error instanceof ApiError && (code === undefined || error.code === code);
}

/** Any thrown value as an ApiError, so screens only ever deal with one error type. */
export function toApiError(error: unknown, fallback: string): ApiError {
  return error instanceof ApiError ? error : new ApiError(0, "client.unexpected", fallback);
}
