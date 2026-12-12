import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { renderHookWithClient } from "../testing/render";
import { usePollUntilSettled } from "./usePollUntilSettled";

interface Thing {
  id: string;
  status: "PENDING" | "DONE";
}

const pending: Thing = { id: "t-1", status: "PENDING" };
const done: Thing = { id: "t-1", status: "DONE" };
const poll = { intervalMs: 1000, timeoutMs: 5000 };

/** Lets pending promises and due timers run inside act. */
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

function setup(read: (id: string) => Promise<Thing | null>, ids: string[] = ["t-1"], tuning = poll) {
  const onRead = vi.fn();
  const hook = renderHookWithClient(
    ({ ids }: { ids: string[] }) =>
      usePollUntilSettled<Thing>({
        ids,
        queryKey: (id) => ["test", id],
        read,
        isSettled: (t) => t.status === "DONE",
        seed: (id) => ({ id, status: "PENDING" }),
        onRead,
        poll: tuning
      }),
    { initialProps: { ids } }
  );
  return { ...hook, onRead };
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("usePollUntilSettled", () => {
  it("reports 'slow' at the deadline itself, even when no read ends after it", async () => {
    const read = vi.fn().mockResolvedValue(pending);
    const { result } = setup(read, ["t-1"], { intervalMs: 1000, timeoutMs: 1500 });

    await tick(1000);
    expect(read).toHaveBeenCalledTimes(1);
    expect(result.current.slow.size).toBe(0);
    await tick(502); // past 1.5 s, before the next interval: only the deadline timer renders
    expect(read).toHaveBeenCalledTimes(1);
    expect(result.current.slow.has("t-1")).toBe(true);
  });

  it("reads one interval after it starts, then every interval, and stops once settled", async () => {
    const read = vi.fn().mockResolvedValueOnce(pending).mockResolvedValue(done);
    const { result, onRead } = setup(read);

    expect(result.current.values.get("t-1")).toEqual(pending); // the seed, no read yet
    await tick(999);
    expect(read).not.toHaveBeenCalled();
    await tick(1);
    expect(read).toHaveBeenCalledTimes(1);
    await tick(1000);
    expect(read).toHaveBeenCalledTimes(2);
    expect(result.current.values.get("t-1")).toEqual(done);
    expect(onRead.mock.calls.map(([t]) => t.status)).toEqual(["PENDING", "DONE"]);

    await tick(10_000);
    expect(read).toHaveBeenCalledTimes(2); // the stop condition
    expect(result.current.slow.size).toBe(0);
  });

  it("treats null (not visible yet) and failed reads as not settled", async () => {
    const read = vi.fn().mockResolvedValueOnce(null).mockRejectedValueOnce(new Error("blip")).mockResolvedValue(done);
    const { result } = setup(read);

    await tick(3000);
    expect(read).toHaveBeenCalledTimes(3);
    expect(result.current.values.get("t-1")).toEqual(done);
    await tick(5000);
    expect(read).toHaveBeenCalledTimes(3);
  });

  it("gives up after the timeout and marks the id slow, until rechecked", async () => {
    const read = vi.fn().mockResolvedValue(pending);
    const { result } = setup(read);

    await tick(4000);
    expect(result.current.slow.size).toBe(0);
    await tick(1000);
    expect(read).toHaveBeenCalledTimes(5);
    expect(result.current.slow.has("t-1")).toBe(true);
    await tick(5000);
    expect(read).toHaveBeenCalledTimes(5);

    read.mockResolvedValue(done);
    act(() => result.current.recheck("t-1"));
    expect(result.current.slow.size).toBe(0);
    await tick(1000);
    expect(read).toHaveBeenCalledTimes(6);
    expect(result.current.values.get("t-1")).toEqual(done);
  });

  it("stops polling an id that leaves the list, and everything on unmount", async () => {
    const read = vi.fn().mockImplementation(async (id: string) => ({ id, status: "PENDING" }));
    const { rerender, unmount } = setup(read, ["t-1", "t-2"]);

    await tick(1000);
    expect(read.mock.calls.map(([id]) => id).sort()).toEqual(["t-1", "t-2"]);
    rerender({ ids: ["t-2"] });
    await tick(1000);
    expect(read.mock.calls.map(([id]) => id).sort()).toEqual(["t-1", "t-2", "t-2"]);

    unmount();
    await tick(10_000);
    expect(read).toHaveBeenCalledTimes(3);
  });

  it("polls again when an id comes back after it had settled (e.g. a second check)", async () => {
    const read = vi.fn().mockResolvedValue(done);
    const { rerender } = setup(read);
    await tick(1000);
    rerender({ ids: [] });
    await tick(3000);
    expect(read).toHaveBeenCalledTimes(1);

    read.mockResolvedValue(pending);
    rerender({ ids: ["t-1"] });
    await tick(2000);
    expect(read).toHaveBeenCalledTimes(3); // the old DONE answer does not stop the new poll
  });

  it("reads a settled seed once (its details come only with a read), then stops", async () => {
    const read = vi.fn().mockResolvedValue(done);
    const { result } = renderHookWithClient(() =>
      usePollUntilSettled<Thing>({ ids: ["t-1"], queryKey: (id) => ["seeded", id], read, isSettled: (t) => t.status === "DONE", seed: () => done, poll })
    );
    await tick(1000);
    expect(read).toHaveBeenCalledOnce();
    await tick(5000);
    expect(read).toHaveBeenCalledOnce();
    expect(result.current.slow.size).toBe(0);
  });
});
