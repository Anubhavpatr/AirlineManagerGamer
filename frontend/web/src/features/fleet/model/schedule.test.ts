import { describe, expect, it } from "vitest";
import {
  addDeparture,
  backToBack,
  blockSegments,
  blocksOverlap,
  blockText,
  clockText,
  durationText,
  fillWeek,
  minuteOfWeek,
  overlapping,
  removeDeparture,
  snapToSlot,
  utilisation,
  utilisationLevel,
  utilisationPercent,
  WEEK_MINUTES,
  weekMinuteText
} from "./schedule";

const SUNDAY = 6 * 1_440;

describe("schedule: snapping", () => {
  it("snaps to the nearest quarter hour and wraps at the end of the week", () => {
    expect(snapToSlot(0)).toBe(0);
    expect(snapToSlot(7)).toBe(0);
    expect(snapToSlot(8)).toBe(15);
    expect(snapToSlot(382)).toBe(375);
    expect(snapToSlot(WEEK_MINUTES - 7)).toBe(0);
    expect(snapToSlot(-10)).toBe(WEEK_MINUTES - 15);
    expect(minuteOfWeek(1, 390)).toBe(1_440 + 390);
  });
});

describe("schedule: overlap", () => {
  it("finds overlapping blocks, and lets back-to-back blocks touch", () => {
    expect(blocksOverlap(0, 600, 600)).toBe(false);
    expect(blocksOverlap(0, 599, 600)).toBe(true);
    expect(blocksOverlap(600, 0, 600)).toBe(false);
    expect(blocksOverlap(100, 100, 600)).toBe(true);
  });

  it("checks modulo the week: a block from Sunday night wraps into Monday", () => {
    const sundayNight = SUNDAY + 22 * 60; // Sunday 22:00, 10 h block ends Monday 08:00
    expect(blocksOverlap(sundayNight, 0, 600)).toBe(true);
    expect(blocksOverlap(sundayNight, 7 * 60, 600)).toBe(true);
    expect(blocksOverlap(sundayNight, 8 * 60, 600)).toBe(false);
    expect([...overlapping([sundayNight, 60, 2_000], 600)].sort((a, b) => a - b)).toEqual([60, sundayNight]);
  });
});

describe("schedule: add, remove, fill", () => {
  it("adds a snapped departure, sorted, unless it overlaps (then names the clash)", () => {
    const first = addDeparture([], 1_447, 600);
    expect(first).toEqual({ ok: true, departures: [1_440 + 0] });
    const second = addDeparture([1_440], 0, 600);
    expect(second).toEqual({ ok: true, departures: [0, 1_440] });
    expect(addDeparture([0, 1_440], 1_440 + 300, 600)).toEqual({ ok: false, clashes: [1_440] });
  });

  it("refuses a Monday departure that a wrapping Sunday block still covers", () => {
    expect(addDeparture([SUNDAY + 22 * 60], 60, 600)).toEqual({ ok: false, clashes: [SUNDAY + 22 * 60] });
  });

  it("removes one departure", () => {
    expect(removeDeparture([0, 600, 1_200], 600)).toEqual([0, 1_200]);
  });

  it("fills the week back to back from Monday 00:00 with as many round trips as fit", () => {
    expect(fillWeek(600)).toEqual(Array.from({ length: 16 }, (_, i) => i * 600));
    expect(fillWeek(1_000)).toHaveLength(10);
    expect(fillWeek(650)[14]).toBe(14 * 650);
    expect(fillWeek(650)).toHaveLength(15);
    expect(overlapping(fillWeek(650), 650).size).toBe(0);
    expect(fillWeek(0)).toEqual([]);
    expect(backToBack(3, 600)).toEqual([0, 600, 1_200]);
  });
});

describe("schedule: utilisation", () => {
  it("is rotations × round trip / 10,080, shown rounded down", () => {
    expect(utilisation(16, 600)).toBeCloseTo(0.952, 3);
    expect(utilisationPercent(utilisation(16, 600))).toBe(95);
    expect(utilisationPercent(0.8999)).toBe(89);
    expect(utilisationPercent(0.9)).toBe(90);
  });

  it("is green at 90 % or more and amber below", () => {
    expect(utilisationLevel(0.9)).toBe("good");
    expect(utilisationLevel(1)).toBe("good");
    expect(utilisationLevel(0.8999)).toBe("low");
    expect(utilisationLevel(0)).toBe("low");
  });
});

describe("schedule: drawing and words", () => {
  it("keeps a block inside one day when it fits", () => {
    expect(blockSegments(360, 600)).toEqual([{ departure: 360, day: 0, start: 360, end: 960, isStart: true, isEnd: true }]);
  });

  it("cuts a block at midnight, and draws a Sunday block on both ends of the week", () => {
    const wrap = blockSegments(SUNDAY + 22 * 60, 600);
    expect(wrap).toEqual([
      { departure: SUNDAY + 1_320, day: 6, start: 1_320, end: 1_440, isStart: true, isEnd: false },
      { departure: SUNDAY + 1_320, day: 0, start: 0, end: 480, isStart: false, isEnd: true }
    ]);
    const long = blockSegments(1_000, 2_000);
    expect(long.map((s) => [s.day, s.start, s.end])).toEqual([
      [0, 1_000, 1_440],
      [1, 0, 1_440],
      [2, 0, 120]
    ]);
  });

  it("words minutes, blocks and durations", () => {
    expect(clockText(375)).toBe("06:15");
    expect(weekMinuteText(1_440 + 375)).toBe("Tuesday 06:15");
    expect(weekMinuteText(SUNDAY, true)).toBe("Sun 00:00");
    expect(blockText(SUNDAY + 1_320, 600)).toBe("Sunday 22:00 to Monday 08:00");
    expect(durationText(630)).toBe("10 h 30 min");
    expect(durationText(600)).toBe("10 h");
    expect(durationText(45)).toBe("45 min");
  });
});
