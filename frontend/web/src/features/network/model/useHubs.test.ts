import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as networkApi from "../api/networkApi";
import { hub, LHR } from "../testing/fixtures";
import { networkKeys } from "./queryKeys";
import { useHubs } from "./useHubs";

const poll = { intervalMs: 1000, timeoutMs: 5000 };
const pendingLhr = hub({ hubId: "h-2", iata: "LHR", status: "PENDING_PAYMENT", activeAt: null, requestedAt: "2026-12-12T11:00:00Z" });
const activeLhr = { ...pendingLhr, status: "ACTIVE" as const, activeAt: "2026-12-12T11:00:05Z" };

/** Lets pending promises and due timers run inside act. */
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date("2026-12-12T12:00:00Z"));
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useHubs", () => {
  it("polls a pending hub found on load through the list until it is ACTIVE, then stops", async () => {
    const list = vi
      .spyOn(networkApi, "listHubs")
      .mockResolvedValueOnce([hub(), pendingLhr])
      .mockResolvedValueOnce([hub(), pendingLhr])
      .mockResolvedValue([hub(), activeLhr]);
    const { result, client } = renderHookWithClient(() => useHubs(poll));
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await tick();
    expect(result.current.list.status).toBe("ready");

    await tick(1000);
    expect(list).toHaveBeenCalledTimes(2);
    await tick(1000);
    expect(list).toHaveBeenCalledTimes(3);
    expect(result.current.list).toMatchObject({ status: "ready", data: [{ hubId: "h-1" }, { hubId: "h-2", status: "ACTIVE" }] });
    expect(result.current.opened).toEqual(["h-2"]);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);

    await tick(10_000);
    expect(list).toHaveBeenCalledTimes(3); // the stop condition
  });

  it("gives up after the timeout ('still processing') until rechecked", async () => {
    const list = vi.spyOn(networkApi, "listHubs").mockResolvedValue([pendingLhr]);
    const { result } = renderHookWithClient(() => useHubs(poll));
    await tick();

    await tick(5000);
    expect(result.current.slow.has("h-2")).toBe(true);
    const reads = list.mock.calls.length;
    await tick(5000);
    expect(list).toHaveBeenCalledTimes(reads);

    list.mockResolvedValue([activeLhr]);
    act(() => result.current.recheck("h-2"));
    await tick(1000);
    expect(result.current.slow.size).toBe(0);
    expect(result.current.list).toMatchObject({ data: [{ status: "ACTIVE" }] });
  });

  it("after buying a pending hub, shows it at once, marks the list stale and polls it", async () => {
    const list = vi.spyOn(networkApi, "listHubs").mockResolvedValueOnce([hub()]).mockResolvedValue([hub(), activeLhr]);
    vi.spyOn(networkApi, "buyHub").mockResolvedValue({ hubId: "h-2", status: "PENDING_PAYMENT", price: 890_000 });
    const { result, client } = renderHookWithClient(() => useHubs(poll));
    await tick();

    await act(async () => {
      expect(await result.current.buy(LHR)).toMatchObject({ ok: true });
    });
    expect(result.current.list).toMatchObject({ data: [{ hubId: "h-1" }, { hubId: "h-2", status: "PENDING_PAYMENT", price: 890_000 }] });
    expect(client.getQueryState(networkKeys.hubs.list())?.isInvalidated).toBe(true);
    expect(list).toHaveBeenCalledOnce();

    await tick(1000);
    expect(result.current.list).toMatchObject({ data: [{}, { hubId: "h-2", status: "ACTIVE" }] });
    expect(result.current.opened).toEqual(["h-2"]);
  });

  it("after a free hub (ACTIVE at once), re-reads the list for the server's copy", async () => {
    const list = vi.spyOn(networkApi, "listHubs").mockResolvedValueOnce([]).mockResolvedValue([activeLhr]);
    vi.spyOn(networkApi, "buyHub").mockResolvedValue({ hubId: "h-2", status: "ACTIVE", price: 0 });
    const { result } = renderHookWithClient(() => useHubs(poll));
    await tick();

    await act(async () => {
      await result.current.buy(LHR);
    });
    await tick();
    expect(list).toHaveBeenCalledTimes(2);
    expect(result.current.list).toMatchObject({ data: [activeLhr] });
    expect(result.current.opened).toEqual(["h-2"]);
  });
});
