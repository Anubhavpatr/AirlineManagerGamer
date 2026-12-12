import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as fleetApi from "../api/fleetApi";
import { aircraft } from "../testing/fixtures";
import { fleetKeys } from "./queryKeys";
import { useFleet } from "./useFleet";

const T0 = Date.parse("2026-12-12T10:00:00Z");
const payPoll = { intervalMs: 1_000, timeoutMs: 5_000 };
const deliveryPoll = { intervalMs: 3_000, timeoutMs: 12_000 };
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

const onItsWay = aircraft({ aircraftId: "a-d", registration: "AM-DLV1", status: "IN_DELIVERY", deliveredAt: null, deliveryDueAt: new Date(T0 + 10_000).toISOString() });
const arrived = { ...onItsWay, status: "IN_SERVICE" as const, deliveredAt: new Date(T0 + 12_000).toISOString(), deliveryDueAt: null };

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(T0);
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useFleet: delivery (round 6)", () => {
  it("does not read during the countdown, polls once due, stops at IN_SERVICE and invalidates Home", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([onItsWay]);
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValueOnce(onItsWay).mockResolvedValue(arrived);
    const { result, client } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await tick();
    expect(result.current.aircraft[0]!.status).toBe("IN_DELIVERY");

    await tick(9_000);
    expect(getAircraft).not.toHaveBeenCalled(); // the clock ticks locally, nothing is read

    // act() flushes the wake-up render at its end, so the wake and the first read take two ticks.
    await tick(1_500); // due at 10 s: the poll starts
    await tick(3_500); // one interval later: the first read
    expect(getAircraft).toHaveBeenCalledTimes(1);
    expect(result.current.aircraft[0]!.status).toBe("IN_DELIVERY");
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(false);

    await tick(3_000);
    expect(getAircraft).toHaveBeenCalledTimes(2);
    expect(result.current.aircraft[0]!.status).toBe("IN_SERVICE");
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);

    await tick(30_000);
    expect(getAircraft).toHaveBeenCalledTimes(2); // the stop condition held
  });

  it("polls at once without a due time, gives up after its timeout ('still arriving'), and rechecks", async () => {
    const noDue = { ...onItsWay, deliveryDueAt: undefined };
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([noDue]);
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(noDue);
    const { result } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    await tick();

    await tick(12_000);
    expect(getAircraft).toHaveBeenCalledTimes(4);
    expect(result.current.slow.has("a-d")).toBe(true);

    getAircraft.mockResolvedValue(arrived);
    act(() => result.current.recheck("a-d"));
    expect(result.current.slow.has("a-d")).toBe(false);
    await tick(3_000);
    expect(result.current.aircraft[0]!.status).toBe("IN_SERVICE");
  });

  it("hands an order from the payment poll to the delivery poll when it is paid", async () => {
    const pending = { ...onItsWay, status: "PENDING_PAYMENT" as const, deliveryDueAt: null };
    const paid = { ...onItsWay, deliveryDueAt: new Date(T0 + 4_000).toISOString() };
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([pending]);
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValueOnce(paid).mockResolvedValue(arrived);
    const { result } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    await tick();

    await tick(1_000);
    expect(result.current.aircraft[0]!.status).toBe("IN_DELIVERY");
    await tick(2_000);
    expect(getAircraft).toHaveBeenCalledTimes(1); // still counting down
    await tick(1_500);
    await tick(3_500);
    expect(getAircraft).toHaveBeenCalledTimes(2);
    expect(result.current.aircraft[0]!.status).toBe("IN_SERVICE");
  });

  it("never lists SOLD aircraft", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft(), aircraft({ aircraftId: "a-sold", status: "SOLD" })]);
    const { result } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    await tick();
    expect(result.current.aircraft.map((a) => a.aircraftId)).toEqual(["a-1"]);
  });
});

describe("useFleet: sell and schedule (round 6)", () => {
  it("sells with the quoted minimum, drops the aircraft and invalidates Home", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    const sell = vi.spyOn(fleetApi, "sellAircraft").mockResolvedValue({ aircraftId: "a-1", value: 20_000_000, requestId: "req-1" });
    const { result, client } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await tick();

    await act(async () => expect(await result.current.sell("a-1", 20_000_000)).toMatchObject({ ok: true, accepted: { value: 20_000_000 } }));
    expect(sell).toHaveBeenCalledWith("a-1", 20_000_000);
    expect(result.current.aircraft).toEqual([]);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    expect(client.getQueryState(fleetKeys.aircraft.list())?.isInvalidated).toBe(true);
  });

  it("returns fleet.sale_value_changed and keeps the aircraft", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    vi.spyOn(fleetApi, "sellAircraft").mockRejectedValue(new ApiError(409, "fleet.sale_value_changed", "x"));
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(aircraft({ wearPercent: 20 }));
    const { result } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    await tick();

    await act(async () => expect(await result.current.sell("a-1", 20_000_000)).toMatchObject({ ok: false, error: { code: "fleet.sale_value_changed" } }));
    await tick();
    expect(result.current.aircraft[0]).toMatchObject({ aircraftId: "a-1", wearPercent: 20 });
  });

  it("saves a schedule, writes the answer into the list and the calendar's cache, and invalidates Home", async () => {
    const assigned = aircraft({ assignment: { routeId: "r-1", weeklyRotations: 1 }, departures: [0], roundTripMinutes: 600, utilisation: 0.06 });
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([assigned]);
    const saved = { ...assigned, assignment: { routeId: "r-1", weeklyRotations: 2 }, departures: [0, 600], utilisation: 0.119 };
    const put = vi.spyOn(fleetApi, "setSchedule").mockResolvedValue(saved);
    const { result, client } = renderHookWithClient(() => useFleet(payPoll, deliveryPoll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await tick();

    await act(async () => expect(await result.current.schedule("a-1", { routeId: "r-1", departures: [0, 600] })).toBeNull());
    expect(put).toHaveBeenCalledWith("a-1", { routeId: "r-1", departures: [0, 600] });
    expect(result.current.aircraft[0]).toEqual(saved);
    expect(client.getQueryData(fleetKeys.aircraft.schedule("a-1"))).toEqual(saved);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
  });
});
