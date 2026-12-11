import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { RouteView } from "../api/networkApi";
import { pollRoute } from "./pollRoute";

const pending: RouteView = {
  routeId: "r-1",
  from: "DXB",
  to: "LHR",
  status: "PENDING_PAYMENT",
  cost: 1_000,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-11T10:00:00Z",
  openedAt: null
};
const active: RouteView = { ...pending, status: "ACTIVE", openedAt: "2026-12-11T10:00:02Z" };
const options = { intervalMs: 1500, timeoutMs: 30_000 };

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe("pollRoute", () => {
  it("reads once per interval until the route is ACTIVE, reporting every read", async () => {
    const fetchRoute = vi.fn().mockResolvedValueOnce(pending).mockResolvedValueOnce(pending).mockResolvedValue(active);
    const onUpdate = vi.fn();
    const outcome = pollRoute("r-1", fetchRoute, { ...options, onUpdate });

    await vi.advanceTimersByTimeAsync(1499);
    expect(fetchRoute).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(fetchRoute).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(3000);

    await expect(outcome).resolves.toEqual({ kind: "settled", route: active });
    expect(fetchRoute).toHaveBeenCalledTimes(3);
    expect(fetchRoute).toHaveBeenCalledWith("r-1");
    expect(onUpdate.mock.calls.map(([r]) => r.status)).toEqual(["PENDING_PAYMENT", "PENDING_PAYMENT", "ACTIVE"]);
  });

  it("stops on CANCELLED", async () => {
    const cancelled = { ...pending, status: "CANCELLED", cancelReason: "wallet.insufficient_funds" } as const;
    const fetchRoute = vi.fn().mockResolvedValue(cancelled);
    const outcome = pollRoute("r-1", fetchRoute, options);

    await vi.advanceTimersByTimeAsync(1500);
    await expect(outcome).resolves.toEqual({ kind: "settled", route: cancelled });
    await vi.advanceTimersByTimeAsync(10_000);
    expect(fetchRoute).toHaveBeenCalledOnce();
  });

  it("gives up after the timeout while the route stays pending", async () => {
    const fetchRoute = vi.fn().mockResolvedValue(pending);
    const outcome = pollRoute("r-1", fetchRoute, options);

    await vi.advanceTimersByTimeAsync(30_000);
    await expect(outcome).resolves.toEqual({ kind: "timeout" });
    expect(fetchRoute).toHaveBeenCalledTimes(20);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(fetchRoute).toHaveBeenCalledTimes(20);
  });

  it("keeps polling through a failed read", async () => {
    const fetchRoute = vi.fn().mockRejectedValueOnce(new ApiError(0, "network.unreachable", "down")).mockResolvedValue(active);
    const outcome = pollRoute("r-1", fetchRoute, options);

    await vi.advanceTimersByTimeAsync(3000);
    await expect(outcome).resolves.toMatchObject({ kind: "settled" });
    expect(fetchRoute).toHaveBeenCalledTimes(2);
  });

  it("stops at once when aborted", async () => {
    const fetchRoute = vi.fn().mockResolvedValue(pending);
    const controller = new AbortController();
    const outcome = pollRoute("r-1", fetchRoute, { ...options, signal: controller.signal });

    await vi.advanceTimersByTimeAsync(1500);
    controller.abort();
    await expect(outcome).resolves.toEqual({ kind: "aborted" });
    await vi.advanceTimersByTimeAsync(10_000);
    expect(fetchRoute).toHaveBeenCalledOnce();
  });
});
