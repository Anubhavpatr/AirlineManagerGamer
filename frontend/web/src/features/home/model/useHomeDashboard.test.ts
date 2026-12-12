import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import * as homeApi from "../api/homeApi";
import { HomeDashboardV1, HomeDashboardV1Schema, NOT_READY } from "../api/homeApi";
import { RouteExpectation } from "./routeExpectation";
import { DEFAULT_RETRY, EXPECTATION_RETRY, useHomeDashboard } from "./useHomeDashboard";

const notReady = () => new ApiError(404, NOT_READY, "not ready");
const base: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};
const route = { id: "r-1", from: "DXB", to: "LHR", fromLat: 0, fromLon: 0, toLat: 0, toLon: 0 };

/** Lets pending promises and due timers run inside act. */
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useHomeDashboard", () => {
  it("reads again while not ready, then while partial, and stops once complete", async () => {
    const get = vi
      .spyOn(homeApi, "getHomeDashboard")
      .mockRejectedValueOnce(notReady())
      .mockResolvedValueOnce({ ...base, wallet: null })
      .mockResolvedValue(base);
    const { result } = renderHookWithClient(() => useHomeDashboard());

    await tick();
    expect(result.current.status).toBe("loading");
    await tick(DEFAULT_RETRY.delayMs);
    expect(result.current.status).toBe("loading"); // partial: not shown yet
    await tick(DEFAULT_RETRY.delayMs);
    expect(result.current).toMatchObject({ status: "ready", dashboard: base });
    expect(get).toHaveBeenCalledTimes(3);

    await tick(10_000);
    expect(get).toHaveBeenCalledTimes(3); // the stop condition
  });

  it("shows the last partial dashboard when the attempts run out", async () => {
    const partial = { ...base, wallet: null };
    const get = vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(partial);
    const { result } = renderHookWithClient(() => useHomeDashboard());

    await tick(DEFAULT_RETRY.attempts * DEFAULT_RETRY.delayMs);
    expect(get).toHaveBeenCalledTimes(DEFAULT_RETRY.attempts);
    expect(result.current).toMatchObject({ status: "ready", dashboard: partial });
    await tick(10_000);
    expect(get).toHaveBeenCalledTimes(DEFAULT_RETRY.attempts);
  });

  it("shows the not-ready error if nothing ever arrived, and reads again on reload", async () => {
    const get = vi.spyOn(homeApi, "getHomeDashboard").mockRejectedValue(notReady());
    const { result } = renderHookWithClient(() => useHomeDashboard());

    await tick(DEFAULT_RETRY.attempts * DEFAULT_RETRY.delayMs);
    expect(result.current).toMatchObject({ status: "error", message: "not ready" });
    expect(get).toHaveBeenCalledTimes(DEFAULT_RETRY.attempts);

    get.mockResolvedValue(base);
    act(() => result.current.reload());
    await tick();
    expect(result.current).toMatchObject({ status: "ready", dashboard: base });
  });

  it("does not read again after another error (retries are the client's rule, off in tests)", async () => {
    const get = vi.spyOn(homeApi, "getHomeDashboard").mockRejectedValue(new ApiError(500, "http.500", "boom"));
    const { result } = renderHookWithClient(() => useHomeDashboard());
    await tick(5_000);
    expect(result.current).toMatchObject({ status: "error", message: "boom" });
    expect(get).toHaveBeenCalledOnce();
  });

  it("with a route expectation, keeps reading a complete but stale dashboard until it shows the change", async () => {
    const expectation: RouteExpectation = { present: ["r-1"], absent: [] };
    const get = vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValueOnce(base).mockResolvedValue({ ...base, routes: [route] });
    const { result } = renderHookWithClient(() => useHomeDashboard(expectation));

    await tick();
    expect(result.current.status).toBe("loading");
    await tick(EXPECTATION_RETRY.delayMs);
    expect(result.current).toMatchObject({ status: "ready", dashboard: { routes: [route] } });
    await tick(10_000);
    expect(get).toHaveBeenCalledTimes(2);
  });

  it("with a route expectation, settles for the stale dashboard when the attempts run out", async () => {
    const get = vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(base);
    const { result } = renderHookWithClient(() => useHomeDashboard({ present: [], absent: ["r-9"] }));
    await tick();
    expect(result.current.status).toBe("ready"); // r-9 is already absent

    const waiting = renderHookWithClient(() => useHomeDashboard({ present: ["r-1"], absent: [] }));
    await tick(EXPECTATION_RETRY.attempts * EXPECTATION_RETRY.delayMs);
    expect(waiting.result.current).toMatchObject({ status: "ready", dashboard: base });
    expect(get).toHaveBeenCalledTimes(1 + EXPECTATION_RETRY.attempts);
  });
});

describe("HomeDashboardV1Schema", () => {
  it("accepts a full dashboard, and one without the additive fleet and hubs fields", () => {
    const full = { ...base, fleet: { aircraft: 3, unassigned: 1 }, hubs: [{ hubId: "h-1", iata: "DXB", latitude: 25.25, longitude: 55.36 }] };
    expect(HomeDashboardV1Schema.parse(full)).toEqual(full);
    expect(HomeDashboardV1Schema.parse(base)).toEqual(base);
    expect(HomeDashboardV1Schema.parse({ ...base, player: null, wallet: null, fleet: null }).fleet).toBeNull();
  });

  it("rejects a dashboard whose shape drifted", () => {
    expect(HomeDashboardV1Schema.safeParse({ ...base, routes: null }).success).toBe(false);
    expect(HomeDashboardV1Schema.safeParse({ ...base, wallet: { cash: "5" } }).success).toBe(false);
    expect(HomeDashboardV1Schema.safeParse({ ...base, hubs: [{ iata: "DXB" }] }).success).toBe(false);
  });
});
