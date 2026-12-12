import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import * as fleetApi from "../api/fleetApi";
import { aircraft, aircraftFixture } from "../testing/fixtures";
import { homeKeys } from "../../home/model/queryKeys";
import { fleetKeys } from "./queryKeys";
import { isWaitingForPayment, useFleet } from "./useFleet";
import { renderHookWithClient } from "../../../shared/testing/render";

const delivered = aircraft({ aircraftId: "a-new", orderedAt: "2026-12-11T12:00:00Z" });
const pendingNew = aircraft({ aircraftId: "a-new", registration: "AM-NEW1", status: "PENDING_PAYMENT", deliveredAt: null, orderedAt: "2026-12-11T12:00:00Z" });
const old = aircraft({ aircraftId: "a-old", registration: "AM-OLD1", orderedAt: "2026-12-01T10:00:00Z" });
const poll = { intervalMs: 1000, timeoutMs: 5000 };

/** Lets pending promises and due timers run inside act. */
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useFleet", () => {
  it("loads the fleet, newest order first", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old, delivered]);
    const { result } = renderHookWithClient(() => useFleet(poll));

    expect(result.current.list.status).toBe("loading");
    await tick();
    expect(result.current.list.status).toBe("ready");
    expect(result.current.aircraft.map((a) => a.aircraftId)).toEqual(["a-new", "a-old"]);
  });

  it("shows a bought aircraft as PENDING_PAYMENT after the 202, then polls it until IN_SERVICE", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old]);
    vi.spyOn(fleetApi, "buyAircraft").mockResolvedValue({ aircraftId: "a-new", status: "PENDING_PAYMENT", price: 40_000_000 });
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValueOnce(pendingNew).mockResolvedValue(delivered);
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();

    await act(async () => {
      await result.current.buy({ modelId: "AM-220", economy: 150, business: 12, first: 0 }, { name: "Swift 220" });
    });
    expect(result.current.aircraft[0]).toMatchObject({ aircraftId: "a-new", modelName: "Swift 220", status: "PENDING_PAYMENT", price: 40_000_000, economy: 150 });

    await tick(1000);
    expect(getAircraft).toHaveBeenCalledTimes(1);
    expect(result.current.aircraft[0]).toMatchObject({ status: "PENDING_PAYMENT", registration: "AM-NEW1" });
    await tick(1000);
    expect(result.current.aircraft[0]!.status).toBe("IN_SERVICE");

    await tick(10_000);
    expect(getAircraft).toHaveBeenCalledTimes(2);
  });

  it("polls pending aircraft found on load and gives up after the timeout ('still processing'), until rechecked", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([pendingNew]);
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(pendingNew);
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();

    await tick(5000);
    expect(getAircraft).toHaveBeenCalledTimes(5);
    expect(result.current.slow.has("a-new")).toBe(true);
    await tick(5000);
    expect(getAircraft).toHaveBeenCalledTimes(5);

    getAircraft.mockResolvedValue(delivered);
    act(() => result.current.recheck("a-new"));
    expect(result.current.slow.has("a-new")).toBe(false);
    await tick(1000);
    expect(result.current.aircraft[0]!.status).toBe("IN_SERVICE");
  });

  it("marks a requested check as pending and polls until it is done", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old]);
    vi.spyOn(fleetApi, "requestCheck").mockResolvedValue({ aircraftId: "a-old", check: "A", cost: 150_000 });
    const getAircraft = vi
      .spyOn(fleetApi, "getAircraft")
      .mockResolvedValueOnce({ ...old, pendingCheck: "A" })
      .mockResolvedValue({ ...old, wearPercent: 0 });
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();

    let outcome: Awaited<ReturnType<typeof result.current.check>> | undefined;
    await act(async () => {
      outcome = await result.current.check("a-old", "A");
    });
    expect(outcome).toEqual({ ok: true, accepted: { aircraftId: "a-old", check: "A", cost: 150_000 } });
    expect(result.current.aircraft[0]!.pendingCheck).toBe("A");

    await tick(2000);
    expect(getAircraft).toHaveBeenCalledTimes(2);
    expect(result.current.aircraft[0]).toMatchObject({ pendingCheck: null, wearPercent: 0 });
  });

  it("applies assign, reconfigure and unassign answers to the list", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old]);
    const assigned = { ...old, assignment: { routeId: "r-1", weeklyRotations: 5 } };
    vi.spyOn(fleetApi, "assignAircraft").mockResolvedValue(assigned);
    vi.spyOn(fleetApi, "unassignAircraft").mockResolvedValue(undefined);
    vi.spyOn(fleetApi, "reconfigureCabin").mockResolvedValue({ ...old, economy: 100, business: 20, first: 10 });
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();

    await act(async () => expect(await result.current.assign("a-old", { routeId: "r-1", weeklyRotations: 5 })).toBeNull());
    expect(result.current.aircraft[0]!.assignment).toEqual({ routeId: "r-1", weeklyRotations: 5 });
    await act(async () => expect(await result.current.unassign("a-old")).toBeNull());
    expect(result.current.aircraft[0]!.assignment).toBeNull();
    await act(async () => expect(await result.current.reconfigure("a-old", { economy: 100, business: 20, first: 10 })).toBeNull());
    expect(result.current.aircraft[0]).toMatchObject({ economy: 100, business: 20, first: 10 });
    expect(result.current.busy.size).toBe(0);
  });

  it("returns a rejection and re-reads the aircraft on a 409, or drops it when it is gone", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old, delivered]);
    vi.spyOn(fleetApi, "assignAircraft").mockRejectedValue(new ApiError(409, "fleet.aircraft_worn_out", "worn"));
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue({ ...old, wearPercent: 85 });
    vi.spyOn(fleetApi, "unassignAircraft").mockRejectedValue(new ApiError(404, "fleet.aircraft_not_found", "gone"));
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();

    let error: ApiError | null = null;
    await act(async () => {
      error = await result.current.assign("a-old", { routeId: "r-1", weeklyRotations: 1 });
    });
    expect(error).toMatchObject({ code: "fleet.aircraft_worn_out" });
    await tick();
    expect(result.current.aircraft.find((a) => a.aircraftId === "a-old")!.wearPercent).toBe(85);

    await act(async () => {
      await result.current.unassign("a-new");
    });
    expect(result.current.aircraft.map((a) => a.aircraftId)).toEqual(["a-old"]);
  });

  it("reports a failed load in plain words", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockRejectedValue(new ApiError(0, "network.unreachable", "x"));
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();
    expect(result.current.list).toEqual({ status: "error", message: "The server could not be reached. Check your connection and try again." });
  });

  it("after an assignment, writes the server's copy, marks the list stale and invalidates Home", async () => {
    const list = vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old]);
    vi.spyOn(fleetApi, "assignAircraft").mockResolvedValue({ ...old, assignment: { routeId: "r-1", weeklyRotations: 3 } });
    const { result, client } = renderHookWithClient(() => useFleet(poll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await tick();

    await act(async () => {
      await result.current.assign("a-old", { routeId: "r-1", weeklyRotations: 3 });
    });
    expect(client.getQueryData(fleetKeys.aircraft.list())).toEqual([{ ...old, assignment: { routeId: "r-1", weeklyRotations: 3 } }]);
    expect(client.getQueryState(fleetKeys.aircraft.list())?.isInvalidated).toBe(true);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    expect(list).toHaveBeenCalledOnce();
  });

  it("marks an aircraft busy while a command is in flight", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([old]);
    let finish: () => void = () => {};
    vi.spyOn(fleetApi, "unassignAircraft").mockReturnValue(new Promise<void>((resolve) => (finish = resolve)));
    const { result } = renderHookWithClient(() => useFleet(poll));
    await tick();

    let done: Promise<unknown> = Promise.resolve();
    act(() => {
      done = result.current.unassign("a-old");
    });
    await tick();
    expect(result.current.busy.has("a-old")).toBe(true);
    await act(async () => {
      finish();
      await done;
    });
    expect(result.current.busy.size).toBe(0);
  });
});

describe("isWaitingForPayment (the polling rule)", () => {
  it("waits for an unpaid order or check", () => {
    expect(isWaitingForPayment({ ...aircraftFixture, status: "PENDING_PAYMENT" })).toBe(true);
    expect(isWaitingForPayment({ ...aircraftFixture, pendingCheck: "A" })).toBe(true);
    expect(isWaitingForPayment(aircraftFixture)).toBe(false);
    expect(isWaitingForPayment({ ...aircraftFixture, status: "CANCELLED" })).toBe(false);
  });
});
