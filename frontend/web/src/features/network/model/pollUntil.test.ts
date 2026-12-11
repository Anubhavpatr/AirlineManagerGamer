import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { audit } from "../testing/fixtures";
import { pollUntil } from "./pollUntil";

const pending = audit({ status: "PENDING_PAYMENT", result: null, completedAt: null });
const done = audit();
const settled = (a: typeof done) => a.status !== "PENDING_PAYMENT";
const options = { intervalMs: 1500, timeoutMs: 30_000 };

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe("pollUntil", () => {
  it("reads once per interval until settled, reporting every read", async () => {
    const read = vi.fn().mockResolvedValueOnce(pending).mockResolvedValue(done);
    const onUpdate = vi.fn();
    const outcome = pollUntil(read, settled, { ...options, onUpdate });

    await vi.advanceTimersByTimeAsync(1499);
    expect(read).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1501);

    await expect(outcome).resolves.toEqual({ kind: "settled", value: done });
    expect(onUpdate.mock.calls.map(([a]) => a.status)).toEqual(["PENDING_PAYMENT", "COMPLETED"]);
  });

  it("treats null (not visible yet) and failed reads as not settled", async () => {
    const read = vi.fn().mockResolvedValueOnce(null).mockRejectedValueOnce(new Error("blip")).mockResolvedValue(done);
    const outcome = pollUntil(read, settled, options);
    await vi.advanceTimersByTimeAsync(4500);
    await expect(outcome).resolves.toEqual({ kind: "settled", value: done });
    expect(read).toHaveBeenCalledTimes(3);
  });

  it("gives up after the timeout", async () => {
    const read = vi.fn().mockResolvedValue(pending);
    const outcome = pollUntil(read, settled, options);
    await vi.advanceTimersByTimeAsync(30_000);
    await expect(outcome).resolves.toEqual({ kind: "timeout" });
    expect(read).toHaveBeenCalledTimes(20);
  });

  it("stops when aborted", async () => {
    const controller = new AbortController();
    const read = vi.fn().mockResolvedValue(pending);
    const outcome = pollUntil(read, settled, { ...options, signal: controller.signal });
    await vi.advanceTimersByTimeAsync(1500);
    controller.abort();
    await expect(outcome).resolves.toEqual({ kind: "aborted" });
    expect(read).toHaveBeenCalledTimes(1);
  });
});
