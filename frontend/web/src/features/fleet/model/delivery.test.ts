import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { renderHookWithClient } from "../../../shared/testing/render";
import { aircraft } from "../testing/fixtures";
import { countdownLabel, countdownText, isDeliveryDue, nextDueAt } from "./delivery";
import { useNow, useWakeAt } from "./useClock";

const T0 = Date.parse("2026-12-12T10:00:00Z");
const iso = (ms: number) => new Date(ms).toISOString();

describe("delivery rules", () => {
  it("counts down in minutes and seconds, then hours, and says 'arriving now' once due", () => {
    expect(countdownText(T0 + 598_000, T0)).toBe("Arrives in 9:58");
    expect(countdownText(T0 + 597_001, T0)).toBe("Arrives in 9:58");
    expect(countdownText(T0 + 3_725_000, T0)).toBe("Arrives in 1:02:05");
    expect(countdownText(T0, T0)).toBe("Arriving now…");
    expect(countdownText(T0 - 5_000, T0)).toBe("Arriving now…");
    expect(countdownLabel(T0 + 61_000, T0)).toBe("Arrives in 1 minute 1 second");
    expect(countdownLabel(T0 + 3_600_000, T0)).toBe("Arrives in 1 hour");
  });

  it("is due once deliveryDueAt has passed, or at once without one", () => {
    const inDelivery = aircraft({ status: "IN_DELIVERY", deliveryDueAt: iso(T0 + 1_000) });
    expect(isDeliveryDue(inDelivery, T0)).toBe(false);
    expect(isDeliveryDue(inDelivery, T0 + 1_000)).toBe(true);
    expect(isDeliveryDue({ ...inDelivery, deliveryDueAt: undefined }, T0)).toBe(true);
    expect(isDeliveryDue(aircraft({ deliveryDueAt: iso(T0 - 1) }), T0)).toBe(false); // IN_SERVICE
  });

  it("finds the next due time in the future", () => {
    const list = [
      aircraft({ status: "IN_DELIVERY", deliveryDueAt: iso(T0 + 9_000) }),
      aircraft({ status: "IN_DELIVERY", deliveryDueAt: iso(T0 + 4_000) }),
      aircraft({ status: "IN_DELIVERY", deliveryDueAt: iso(T0 - 4_000) }),
      aircraft({ deliveryDueAt: iso(T0 + 1_000) })
    ];
    expect(nextDueAt(list, T0)).toBe(T0 + 4_000);
    expect(nextDueAt([], T0)).toBeNull();
  });
});

describe("clock hooks (fake timers)", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(T0);
  });
  afterEach(() => vi.useRealTimers());

  it("useNow ticks every interval while enabled, and not at all when disabled", () => {
    const { result } = renderHookWithClient(() => useNow(1_000));
    expect(result.current).toBe(T0);
    act(() => void vi.advanceTimersByTime(3_000));
    expect(result.current).toBe(T0 + 3_000);

    const off = renderHookWithClient(() => useNow(1_000, false));
    act(() => void vi.advanceTimersByTime(3_000));
    expect(off.result.current).toBe(T0 + 3_000); // the time it was rendered, never updated
    expect(vi.getTimerCount()).toBe(1); // only the enabled hook's interval
  });

  it("useWakeAt re-renders once at the given instant", () => {
    let renders = 0;
    const { result } = renderHookWithClient(() => {
      renders += 1;
      return useWakeAt(T0 + 5_000);
    });
    const before = renders;
    act(() => void vi.advanceTimersByTime(4_999));
    expect(renders).toBe(before);
    act(() => void vi.advanceTimersByTime(2));
    expect(renders).toBe(before + 1);
    expect(result.current).toBeGreaterThanOrEqual(T0 + 5_000);
  });
});
