import { z } from "zod";
import { ApiContractError, ApiError } from "./ApiError";

/**
 * The only fetch wrapper. Attaches the access token, maps RFC 9457 ProblemDetail responses to
 * ApiError (status + the server's stable `code`), and parses every successful body with the
 * endpoint's zod schema: what it returns has been checked, and a body that fails the schema is an
 * ApiContractError, never a value with undefined fields. Only `features/<feature>/api` modules call it.
 */
const API_BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? "/api";

type TokenProvider = () => string | null;
type UnauthorizedHandler = () => void;
type Method = "GET" | "POST" | "PUT" | "DELETE";

let tokenProvider: TokenProvider = () => null;
let onUnauthorized: UnauthorizedHandler = () => {};

/** Called once by the app shell. */
export function configureHttpClient(options: { token: TokenProvider; onUnauthorized: UnauthorizedHandler }) {
  tokenProvider = options.token;
  onUnauthorized = options.onUnauthorized;
}

export function httpGet<S extends z.ZodType>(path: string, schema: S): Promise<z.output<S>> {
  return send("GET", path, undefined, schema);
}

export function httpPost<S extends z.ZodType>(path: string, body: unknown, schema: S): Promise<z.output<S>> {
  return send("POST", path, body, schema);
}

export function httpPut<S extends z.ZodType>(path: string, body: unknown, schema: S): Promise<z.output<S>> {
  return send("PUT", path, body, schema);
}

/** For commands that answer 204: the body, if any, is ignored. */
export async function httpDelete(path: string): Promise<void> {
  await send("DELETE", path, undefined, null);
}

/**
 * @deprecated Unvalidated cast; kept only while the features move to httpGet/httpPost/httpPut/httpDelete.
 */
export async function request<T>(method: Method, path: string, body?: unknown): Promise<T> {
  const response = await call(method, path, body);
  return (response.status === 204 ? undefined : await response.json()) as T;
}

async function send<S extends z.ZodType>(method: Method, path: string, body: unknown, schema: S | null): Promise<z.output<S>> {
  const response = await call(method, path, body);
  if (schema === null) return undefined as z.output<S>;

  const endpoint = `${method} ${path}`;
  let json: unknown;
  try {
    json = response.status === 204 ? undefined : await response.json();
  } catch {
    throw contractError(response.status, endpoint, "the body is not JSON");
  }
  const parsed = schema.safeParse(json);
  if (!parsed.success) throw contractError(response.status, endpoint, z.prettifyError(parsed.error));
  return parsed.data;
}

function contractError(status: number, endpoint: string, issues: string): ApiContractError {
  console.error(`[api] ${endpoint} answered ${status} with a body that does not match its contract:\n${issues}`);
  return new ApiContractError(status, endpoint, issues);
}

/** Sends the request; resolves to a 2xx response, throws ApiError otherwise. */
async function call(method: Method, path: string, body: unknown): Promise<Response> {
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
  if (response.ok) return response;

  const problem = await readProblem(response);
  if (response.status === 401 && token) {
    onUnauthorized(); // expired or rejected token: back to login
  }
  throw problem;
}

async function readProblem(response: Response): Promise<ApiError> {
  try {
    const json = (await response.json()) as { code?: unknown; detail?: unknown; title?: unknown };
    const text = (value: unknown) => (typeof value === "string" && value.length > 0 ? value : undefined);
    return new ApiError(
      response.status,
      text(json.code) ?? `http.${response.status}`,
      text(json.detail) ?? text(json.title) ?? `Request failed (${response.status})`
    );
  } catch {
    return new ApiError(response.status, `http.${response.status}`, `Request failed (${response.status})`);
  }
}
