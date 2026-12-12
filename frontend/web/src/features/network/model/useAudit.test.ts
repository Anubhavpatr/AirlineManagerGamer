import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as networkApi from "../api/networkApi";
import { audit } from "../testing/fixtures";
import { useAudit } from "./useAudit";

const poll = { intervalMs: 1000, timeoutMs: 5000 };
const pending = audit({ auditId: "a-2", status: "PENDING_PAYMENT", result: null, completedAt: null, requestedAt: "2026-12-12T11:00:00Z" });
const completed = audit({ auditId: "a-2", requestedAt: "2026-12-12T11:00:00Z" });

/** Lets pending promises and due timers run inside act. */
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useAudit", () => {
  it("reads the pair's past audits: the newest is current, the newest completed is the result", async () => {
    const older = audit({ auditId: "a-1" });
    vi.spyOn(networkApi, "listAudits").mockResolvedValue([audit({ auditId: "a-3", status: "CANCELLED", result: null, cost: 60_000 }), older]);
    const { result } = renderHookWithClient(() => useAudit("DXB", "LHR", poll));
    expect(result.current.loading).toBe(true);
    await tick();

    expect(result.current).toMatchObject({ loading: false, current: { auditId: "a-3" }, latestResult: { auditId: "a-1" }, lastCost: 60_000 });
  });

  it("requests an audit, shows it pending at once, polls it until COMPLETED, then stops, and invalidates Home", async () => {
    vi.spyOn(networkApi, "listAudits").mockResolvedValue([]);
    vi.spyOn(networkApi, "requestAudit").mockResolvedValue({ auditId: "a-2", status: "PENDING_PAYMENT", cost: 50_000 });
    const getAudit = vi.spyOn(networkApi, "getAudit").mockResolvedValueOnce(pending).mockResolvedValue(completed);
    const { result, client } = renderHookWithClient(() => useAudit("DXB", "LHR", poll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await tick();

    await act(() => result.current.request());
    expect(result.current).toMatchObject({ current: { auditId: "a-2", status: "PENDING_PAYMENT" }, lastCost: 50_000, requesting: false });
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);

    await tick(1000);
    expect(result.current.current?.status).toBe("PENDING_PAYMENT");
    await tick(1000);
    expect(result.current).toMatchObject({ current: completed, latestResult: completed });
    await tick(10_000);
    expect(getAudit).toHaveBeenCalledTimes(2); // the stop condition
  });

  it("reads an audit accepted as already settled once, for its result", async () => {
    vi.spyOn(networkApi, "listAudits").mockResolvedValue([]);
    vi.spyOn(networkApi, "requestAudit").mockResolvedValue({ auditId: "a-2", status: "COMPLETED", cost: 50_000 });
    const getAudit = vi.spyOn(networkApi, "getAudit").mockResolvedValue(completed);
    const { result } = renderHookWithClient(() => useAudit("DXB", "LHR", poll));
    await tick();

    await act(() => result.current.request());
    expect(result.current.current?.result).toBeNull();
    await tick(1000);
    expect(result.current.latestResult?.result).not.toBeNull();
    await tick(5000);
    expect(getAudit).toHaveBeenCalledOnce();
  });

  it("keeps the server's rejection, and forgets it (and stops polling) when the pair changes", async () => {
    vi.spyOn(networkApi, "listAudits").mockImplementation(async (_from, to) => (to === "LHR" ? [pending] : []));
    vi.spyOn(networkApi, "requestAudit").mockRejectedValue(new ApiError(409, "network.hub_required", "no hub"));
    const getAudit = vi.spyOn(networkApi, "getAudit").mockResolvedValue(pending);
    const { result, rerender } = renderHookWithClient(({ to }: { to: string }) => useAudit("DXB", to, poll), { initialProps: { to: "LHR" } });
    await tick();
    await act(() => result.current.request());
    expect(result.current.error).toMatchObject({ code: "network.hub_required" });
    await tick(1000);
    expect(getAudit).toHaveBeenCalledOnce(); // the pending audit found on load is polled

    rerender({ to: "MAN" });
    await tick();
    expect(result.current).toMatchObject({ error: null, current: null });
    await tick(5000);
    expect(getAudit).toHaveBeenCalledOnce();
  });
});
