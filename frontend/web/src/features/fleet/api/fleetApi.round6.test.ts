import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { getSaleQuote } from "./fleetApi";

function respond(status: number, body?: unknown) {
  return vi.fn(async () => new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

function lastCall(fetchMock: ReturnType<typeof respond>) {
  const [url, init] = fetchMock.mock.calls[fetchMock.mock.calls.length - 1] as unknown as [string, RequestInit & { body?: string }];
  return { url, method: init.method, body: init.body ? (JSON.parse(init.body) as unknown) : undefined };
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

/**
 * The sale quote's encoded aircraft id. Selling, `fleet.sale_value_changed` and the schedule are
 * interactions in fleetApi.pact.test.ts (ADR 0034, P10-c).
 */
describe("fleetApi (round 6: sale and schedule)", () => {
  it("reads the sale quote", async () => {
    const quote = { value: 25_000_000, partsValue: 4_000_000, ageBand: 2, wear: 10 };
    const fetchMock = respond(200, quote);
    vi.stubGlobal("fetch", fetchMock);

    await expect(getSaleQuote("a/1")).resolves.toEqual(quote);
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft/a%2F1/sale-quote", method: "GET" });
  });
});
