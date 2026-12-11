import { ApiError } from "./ApiError";

/**
 * The only fetch wrapper. Attaches the access token, parses JSON and maps RFC 9457 ProblemDetail
 * responses to ApiError. Only `features/<feature>/api` modules call it.
 */
const API_BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? "/api";

type TokenProvider = () => string | null;
type UnauthorizedHandler = () => void;

let tokenProvider: TokenProvider = () => null;
let onUnauthorized: UnauthorizedHandler = () => {};

/** Called once by the app shell. */
export function configureHttpClient(options: { token: TokenProvider; onUnauthorized: UnauthorizedHandler }) {
  tokenProvider = options.token;
  onUnauthorized = options.onUnauthorized;
}

export async function request<T>(method: "GET" | "POST" | "PUT" | "DELETE", path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const token = tokenProvider();
  if (token) headers["Authorization"] = `Bearer ${token}`;

  let response: Response;
  try {
    response = await fetch(`${API_BASE_URL}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body)
    });
  } catch {
    throw new ApiError(0, "network.unreachable", "The server could not be reached.");
  }

  if (response.ok) {
    return (response.status === 204 ? undefined : await response.json()) as T;
  }

  const problem = await readProblem(response);
  if (response.status === 401 && token) {
    onUnauthorized(); // expired or rejected token: back to login
  }
  throw problem;
}

async function readProblem(response: Response): Promise<ApiError> {
  try {
    const json = (await response.json()) as { code?: string; detail?: string; title?: string };
    return new ApiError(
      response.status,
      json.code ?? `http.${response.status}`,
      json.detail ?? json.title ?? `Request failed (${response.status})`
    );
  } catch {
    return new ApiError(response.status, `http.${response.status}`, `Request failed (${response.status})`);
  }
}
