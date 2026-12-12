import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as api from "../api/operationsApi";
import { study } from "../testing/fixtures";
import { operationsKeys } from "./queryKeys";
import { useStudies } from "./useStudies";

const poll = { intervalMs: 1000, timeoutMs: 5000 };
const fares = { economy: 540, business: 1404, first: 2430 };
const pending = study({ status: "PENDING_PAYMENT", result: null, gameDay: null, ageGameDays: null });
const completed = study();

const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useStudies", () => {
  it("requests a simulation, shows it pending at once, polls until COMPLETED, then stops, invalidating Home", async () => {
    const requestSimulation = vi.spyOn(api, "requestSimulation").mockResolvedValue({ studyId: "s-1", status: "PENDING_PAYMENT", cost: 5_000 });
    const getStudy = vi.spyOn(api, "getStudy").mockResolvedValueOnce(pending).mockResolvedValue(completed);
    const { result, client } = renderHookWithClient(() => useStudies(poll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });

    await act(() => result.current.request({ routeId: "r-1", kind: "SIMULATION", fares }));
    expect(requestSimulation).toHaveBeenCalledWith("r-1", fares);
    expect(result.current.of("r-1").study).toMatchObject({ studyId: "s-1", status: "PENDING_PAYMENT", cost: 5_000, result: null });
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true); // the fee leaves the wallet

    client.setQueryData(homeKeys.dashboard(), { cached: true }); // fresh again
    await tick(1000);
    expect(result.current.of("r-1").study?.status).toBe("PENDING_PAYMENT");
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(false);
    await tick(1000);
    expect(result.current.of("r-1").study).toEqual(completed);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true); // completed: Home and the wallet

    await tick(10_000);
    expect(getStudy).toHaveBeenCalledTimes(2); // the stop condition
    expect(result.current.of("r-1").slow).toBe(false);
  });

  it("stops at CANCELLED and keeps the cancelled study", async () => {
    vi.spyOn(api, "requestAudit").mockResolvedValue({ studyId: "s-2", status: "PENDING_PAYMENT", cost: 30_000 });
    const cancelled = study({ studyId: "s-2", kind: "AUDIT", status: "CANCELLED", result: null, cancelReason: "wallet.insufficient_funds" });
    const getStudy = vi.spyOn(api, "getStudy").mockResolvedValue(cancelled);
    const { result } = renderHookWithClient(() => useStudies(poll));

    await act(() => result.current.request({ routeId: "r-1", kind: "AUDIT", from: "DXB", to: "LHR" }));
    await tick(1000);
    expect(result.current.of("r-1").study).toEqual(cancelled);
    await tick(10_000);
    expect(getStudy).toHaveBeenCalledOnce();
  });

  it("reads a study accepted as already completed once, for its result", async () => {
    vi.spyOn(api, "requestSimulation").mockResolvedValue({ studyId: "s-1", status: "COMPLETED", cost: 5_000 });
    const getStudy = vi.spyOn(api, "getStudy").mockResolvedValue(completed);
    const { result } = renderHookWithClient(() => useStudies(poll));
    await act(() => result.current.request({ routeId: "r-1", kind: "SIMULATION", fares }));
    expect(result.current.of("r-1").study?.result).toBeNull();
    await tick(1000);
    expect(result.current.of("r-1").study?.result).not.toBeNull();
    await tick(5000);
    expect(getStudy).toHaveBeenCalledOnce();
  });

  it("gives up after the timeout ('still processing'), and Check again polls once more", async () => {
    vi.spyOn(api, "requestSimulation").mockResolvedValue({ studyId: "s-1", status: "PENDING_PAYMENT", cost: 5_000 });
    const getStudy = vi.spyOn(api, "getStudy").mockResolvedValue(pending);
    const { result } = renderHookWithClient(() => useStudies(poll));
    await act(() => result.current.request({ routeId: "r-1", kind: "SIMULATION", fares }));
    await tick(6000);
    expect(result.current.of("r-1").slow).toBe(true);
    const reads = getStudy.mock.calls.length;
    await tick(5000);
    expect(getStudy).toHaveBeenCalledTimes(reads);

    getStudy.mockResolvedValue(completed);
    act(() => result.current.recheck("r-1"));
    expect(result.current.of("r-1").slow).toBe(false);
    await tick(1000);
    expect(result.current.of("r-1").study?.status).toBe("COMPLETED");
  });

  it("keeps the server's rejection per route, and follows nothing", async () => {
    vi.spyOn(api, "requestSimulation").mockRejectedValue(new ApiError(409, "operations.route_closed", "closed"));
    const getStudy = vi.spyOn(api, "getStudy");
    const { result, client } = renderHookWithClient(() => useStudies(poll));
    await act(() => result.current.request({ routeId: "r-1", kind: "SIMULATION", fares }));
    expect(result.current.of("r-1")).toMatchObject({ study: null, error: { code: "operations.route_closed" } });
    expect(result.current.of("r-2").error).toBeNull();
    await tick(3000);
    expect(getStudy).not.toHaveBeenCalled();
    expect(client.getQueryData(operationsKeys.studies.detail("s-1"))).toBeUndefined();
  });
});
