import { overrideApiBaseUrl } from "./httpClient";

/**
 * Test-only entry to the http client's base URL (ADR 0034). Pact tests call
 * `setApiBaseUrlForTests(`${mockserver.url}/api`)` so the real api functions talk to the Pact mock
 * server; `null` restores the default (`VITE_API_BASE_URL ?? "/api"`). Never imported by app code.
 */
export function setApiBaseUrlForTests(url: string | null): void {
  overrideApiBaseUrl(url);
}
