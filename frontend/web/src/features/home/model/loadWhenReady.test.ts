import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { HomeDashboardV1, NOT_READY } from "../api/homeApi";
import { loadWhenReady } from "./loadWhenReady";

const notReady = () => new ApiError(404, NOT_READY, "not ready");
const base: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};
const options = { attempts: 5, delayMs: 10, sleep: () => Promise.resolve() };

describe("loadWhenReady", () => {
  it("retries while not ready, then returns the complete dashboard", async () => {
    const fetch = vi.fn().mockRejectedValueOnce(notReady()).mockResolvedValueOnce({ ...base, wallet: null }).mockResolvedValue(base);

    await expect(loadWhenReady(fetch, options)).resolves.toEqual(base);
    expect(fetch).toHaveBeenCalledTimes(3);
  });

  it("returns the last partial dashboard when attempts run out", async () => {
    const partial = { ...base, wallet: null };
    const fetch = vi.fn().mockResolvedValue(partial);

    await expect(loadWhenReady(fetch, options)).resolves.toEqual(partial);
    expect(fetch).toHaveBeenCalledTimes(5);
  });

  it("rethrows not-ready if nothing ever arrived", async () => {
    const fetch = vi.fn().mockRejectedValue(notReady());
    await expect(loadWhenReady(fetch, options)).rejects.toMatchObject({ code: NOT_READY });
  });

  it("does not retry other errors", async () => {
    const fetch = vi.fn().mockRejectedValue(new ApiError(500, "http.500", "boom"));
    await expect(loadWhenReady(fetch, options)).rejects.toMatchObject({ code: "http.500" });
    expect(fetch).toHaveBeenCalledOnce();
  });

  it("with isFresh, keeps reloading a complete but stale dashboard, then returns the fresh one", async () => {
    const route = { id: "r-1", from: "DXB", to: "LHR", fromLat: 0, fromLon: 0, toLat: 0, toLon: 0 };
    const fetch = vi.fn().mockResolvedValueOnce(base).mockResolvedValue({ ...base, routes: [route] });
    const isFresh = (d: HomeDashboardV1) => d.routes.some((r) => r.id === "r-1");

    await expect(loadWhenReady(fetch, { ...options, isFresh })).resolves.toMatchObject({ routes: [route] });
    expect(fetch).toHaveBeenCalledTimes(2);
  });

  it("with isFresh, settles for the stale dashboard when attempts run out", async () => {
    const fetch = vi.fn().mockResolvedValue(base);
    await expect(loadWhenReady(fetch, { ...options, isFresh: () => false })).resolves.toEqual(base);
    expect(fetch).toHaveBeenCalledTimes(5);
  });
});
