import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { audit } from "../testing/fixtures";
import { getAudit, listAudits } from "./networkApi";

function respond(status: number, body?: unknown) {
  return vi.fn().mockResolvedValue(
    new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } })
  );
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

/**
 * An audit list holding a pending audit (`result` and `completedAt` null) next to a completed one: the
 * pact's list interaction has only a completed audit. Hubs, hub and route quotes, the round 4 route
 * fields, requesting an audit and the mapped codes are interactions in networkApi.pact.test.ts
 * (ADR 0034, P10-c).
 */
describe("networkApi: audits", () => {
  it("lists the audits of a pair and reads one, keeping a null result", async () => {
    const pending = audit({ auditId: "a-2", status: "PENDING_PAYMENT", completedAt: null, result: null });
    const fetchMock = respond(200, [pending, audit()]);
    vi.stubGlobal("fetch", fetchMock);
    await expect(listAudits("DXB", "LHR")).resolves.toEqual([pending, audit()]);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/audits?from=DXB&to=LHR");

    const one = respond(200, pending);
    vi.stubGlobal("fetch", one);
    await expect(getAudit("a-2")).resolves.toEqual(pending);
    expect(one.mock.calls[0]![0]).toBe("/api/network/audits/a-2");
  });
});
