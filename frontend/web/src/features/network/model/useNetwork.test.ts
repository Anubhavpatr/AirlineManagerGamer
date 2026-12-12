import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../api/networkApi";
import { RouteView } from "../api/networkApi";
import { homeKeys } from "../../home/model/queryKeys";
import { networkKeys } from "./queryKeys";
import { useNetwork } from "./useNetwork";
import { renderHookWithClient } from "../../../shared/testing/render";

const active: RouteView = {
  routeId: "r-old",
  from: "JFK",
  to: "LHR",
  status: "ACTIVE",
  cost: 2_000,
  distanceKm: 5_540,
  cancelReason: null,
  requestedAt: "2026-12-10T10:00:00Z",
  openedAt: "2026-12-10T10:00:01Z"
};
const pendingNew: RouteView = {
  routeId: "r-new",
  from: "DXB",
  to: "LHR",
  status: "PENDING_PAYMENT",
  cost: 1_000,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-11T10:00:00Z",
  openedAt: null
};
const poll = { intervalMs: 1000, timeoutMs: 5000 };

/** Lets pending promises and due timers run inside act. */
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useNetwork", () => {
  it("loads the routes, newest first", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([active, { ...pendingNew, status: "CANCELLED" }]);
    const { result } = renderHookWithClient(() => useNetwork(poll));

    expect(result.current.list.status).toBe("loading");
    await tick();
    expect(result.current.list.status).toBe("ready");
    expect(result.current.routes.map((r) => r.routeId)).toEqual(["r-new", "r-old"]);
  });

  it("shows a new route as PENDING_PAYMENT after the 202, then polls it until ACTIVE", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([active]);
    vi.spyOn(networkApi, "openRoute").mockResolvedValue({ routeId: "r-new", status: "PENDING_PAYMENT", cost: 1_000 });
    const getRoute = vi
      .spyOn(networkApi, "getRoute")
      .mockResolvedValueOnce(pendingNew)
      .mockResolvedValue({ ...pendingNew, status: "ACTIVE", openedAt: "2026-12-11T10:00:02Z" });
    const { result } = renderHookWithClient(() => useNetwork(poll));
    await tick();

    let outcome: Awaited<ReturnType<typeof result.current.open>> | undefined;
    await act(async () => {
      outcome = await result.current.open({ from: "DXB", to: "LHR" });
    });
    expect(outcome).toEqual({ ok: true, accepted: { routeId: "r-new", status: "PENDING_PAYMENT", cost: 1_000 } });
    expect(result.current.routes[0]).toMatchObject({ routeId: "r-new", from: "DXB", to: "LHR", status: "PENDING_PAYMENT", cost: 1_000 });

    await tick(1000);
    expect(getRoute).toHaveBeenCalledTimes(1);
    expect(result.current.routes[0]!.status).toBe("PENDING_PAYMENT");
    await tick(1000);
    expect(getRoute).toHaveBeenCalledTimes(2);
    expect(result.current.routes[0]).toMatchObject({ status: "ACTIVE", distanceKm: 5_492 });
    expect(result.current.changes.opened).toEqual(["r-new"]);

    await tick(10_000);
    expect(getRoute).toHaveBeenCalledTimes(2);
  });

  it("polls pending routes found on load, and marks them slow after the timeout", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([pendingNew]);
    const getRoute = vi.spyOn(networkApi, "getRoute").mockResolvedValue(pendingNew);
    const { result } = renderHookWithClient(() => useNetwork(poll));
    await tick();

    await tick(5000);
    expect(getRoute).toHaveBeenCalledTimes(5);
    expect(result.current.slow.has("r-new")).toBe(true);
    await tick(5000);
    expect(getRoute).toHaveBeenCalledTimes(5);

    // Check again: polling restarts, and this time the wallet has answered.
    getRoute.mockResolvedValue({ ...pendingNew, status: "CANCELLED", cancelReason: "wallet.insufficient_funds" });
    act(() => result.current.recheck("r-new"));
    expect(result.current.slow.has("r-new")).toBe(false);
    await tick(1000);
    expect(result.current.routes[0]).toMatchObject({ status: "CANCELLED", cancelReason: "wallet.insufficient_funds" });
    expect(result.current.changes.opened).toEqual([]);
  });

  it("stops polling on unmount", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([pendingNew]);
    const getRoute = vi.spyOn(networkApi, "getRoute").mockResolvedValue(pendingNew);
    const { unmount } = renderHookWithClient(() => useNetwork(poll));
    await tick();
    await tick(1000);
    expect(getRoute).toHaveBeenCalledTimes(1);

    unmount();
    await tick(10_000);
    expect(getRoute).toHaveBeenCalledTimes(1);
  });

  it("returns the server's rejection of an open", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    const rejection = new ApiError(409, "network.route_exists", "exists");
    vi.spyOn(networkApi, "openRoute").mockRejectedValue(rejection);
    const { result } = renderHookWithClient(() => useNetwork(poll));
    await tick();

    let outcome: unknown;
    await act(async () => {
      outcome = await result.current.open({ from: "DXB", to: "LHR" });
    });
    expect(outcome).toEqual({ ok: false, error: rejection });
    expect(result.current.routes).toEqual([]);
  });

  it("closes an ACTIVE route and records it as closed", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([active]);
    const closeRoute = vi.spyOn(networkApi, "closeRoute").mockResolvedValue(undefined);
    const { result } = renderHookWithClient(() => useNetwork(poll));
    await tick();

    let error: unknown = "unset";
    await act(async () => {
      error = await result.current.close("r-old");
    });
    expect(error).toBeNull();
    expect(closeRoute).toHaveBeenCalledWith("r-old");
    expect(result.current.routes[0]!.status).toBe("CLOSED");
    expect(result.current.changes.closed).toEqual(["r-old"]);
    expect(result.current.closing.size).toBe(0);
  });

  it("refreshes a route the server says is no longer active", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([active]);
    vi.spyOn(networkApi, "closeRoute").mockRejectedValue(new ApiError(409, "network.route_not_active", "not active"));
    vi.spyOn(networkApi, "getRoute").mockResolvedValue({ ...active, status: "CLOSED" });
    const { result } = renderHookWithClient(() => useNetwork(poll));
    await tick();

    let error: ApiError | null = null;
    await act(async () => {
      error = await result.current.close("r-old");
    });
    expect(error).toMatchObject({ code: "network.route_not_active" });
    await tick();
    expect(result.current.routes[0]!.status).toBe("CLOSED");
    expect(result.current.changes.closed).toEqual([]);
  });

  it("reports a failed load with a friendly message", async () => {
    vi.spyOn(networkApi, "listRoutes").mockRejectedValue(new ApiError(0, "network.unreachable", "x"));
    const { result } = renderHookWithClient(() => useNetwork(poll));
    await tick();
    expect(result.current.list).toEqual({
      status: "error",
      message: "The server could not be reached. Check your connection and try again."
    });
  });

  it("after a close, marks the route list stale (without re-reading it now) and invalidates Home and the hubs", async () => {
    const listRoutes = vi.spyOn(networkApi, "listRoutes").mockResolvedValue([active]);
    vi.spyOn(networkApi, "closeRoute").mockResolvedValue(undefined);
    const { result, client } = renderHookWithClient(() => useNetwork(poll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    client.setQueryData(networkKeys.hubs.list(), []);
    await tick();

    await act(async () => {
      await result.current.close("r-old");
    });
    await tick();

    expect(client.getQueryState(networkKeys.routes.list())?.isInvalidated).toBe(true);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    expect(client.getQueryState(networkKeys.hubs.list())?.isInvalidated).toBe(true);
    expect(listRoutes).toHaveBeenCalledOnce(); // the cache already holds the server's answer
    expect(result.current.routes[0]!.status).toBe("CLOSED");
  });

  it("shows the routes cached by another page at once, and re-reads them in the background", async () => {
    const listRoutes = vi.spyOn(networkApi, "listRoutes").mockResolvedValue([active, pendingNew]);
    vi.spyOn(networkApi, "getRoute").mockResolvedValue(pendingNew);
    const { result, client } = renderHookWithClient(() => useNetwork(poll));
    await tick();
    expect(listRoutes).toHaveBeenCalledOnce();

    const second = renderHookWithClient(() => useNetwork(poll), { client });
    expect(second.result.current.list.status).toBe("ready");
    expect(second.result.current.routes).toHaveLength(2);
    await tick();
    expect(listRoutes).toHaveBeenCalledTimes(2);
    expect(result.current.routes).toHaveLength(2);
  });
});
