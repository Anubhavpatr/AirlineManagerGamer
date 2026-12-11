import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { aircraftFixture } from "../testing/fixtures";
import { Aircraft } from "../api/fleetApi";
import { isWaitingForPayment, pollAircraft } from "./pollAircraft";

const pending: Aircraft = { ...aircraftFixture, status: "PENDING_PAYMENT", deliveredAt: null };
const options = { intervalMs: 1000, timeoutMs: 5000 };

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe("pollAircraft", () => {
  it("waits for an unpaid order or check", () => {
    expect(isWaitingForPayment(pending)).toBe(true);
    expect(isWaitingForPayment({ ...aircraftFixture, pendingCheck: "A" })).toBe(true);
    expect(isWaitingForPayment(aircraftFixture)).toBe(false);
    expect(isWaitingForPayment({ ...aircraftFixture, status: "CANCELLED" })).toBe(false);
  });

  it("reads every interval until the aircraft is delivered", async () => {
    const fetchAircraft = vi.fn().mockResolvedValueOnce(pending).mockResolvedValue(aircraftFixture);
    const onUpdate = vi.fn();
    const outcome = pollAircraft("a-1", fetchAircraft, { ...options, onUpdate });

    await vi.advanceTimersByTimeAsync(999);
    expect(fetchAircraft).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(fetchAircraft).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(1000);

    await expect(outcome).resolves.toEqual({ kind: "settled", aircraft: aircraftFixture });
    expect(onUpdate).toHaveBeenCalledTimes(2);
  });

  it("keeps polling after a failed read, and gives up at the timeout", async () => {
    const fetchAircraft = vi.fn().mockRejectedValueOnce(new Error("blip")).mockResolvedValue(pending);
    const outcome = pollAircraft("a-1", fetchAircraft, options);

    await vi.advanceTimersByTimeAsync(5000);
    await expect(outcome).resolves.toEqual({ kind: "timeout" });
    expect(fetchAircraft).toHaveBeenCalledTimes(5);
  });

  it("stops at once when aborted", async () => {
    const controller = new AbortController();
    const fetchAircraft = vi.fn().mockResolvedValue(pending);
    const outcome = pollAircraft("a-1", fetchAircraft, { ...options, signal: controller.signal });

    controller.abort();
    await expect(outcome).resolves.toEqual({ kind: "aborted" });
    expect(fetchAircraft).not.toHaveBeenCalled();
  });
});
