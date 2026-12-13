import { describe, expect, it } from "vitest";
import { entry, points } from "../testing/fixtures";
import { allocationError, capShare, maxAllocatable } from "./points";
import { ownRow, pageCount, pageNav } from "./ranking";
import { nextThresholdText, starsLabel, starsView, tierOfStars } from "./stars";
import { averageText, stripDescription, stripLayout } from "./strip";
import { ordinal, previousPositionOf, trendOf } from "./trend";

describe("stars and tier labels", () => {
  it.each([
    [null, "no stars yet"],
    [undefined, "no stars yet"],
    [0, "no stars yet"],
    [1, "1 star"],
    [2, "2 stars"],
    [10, "10 stars"]
  ])("starsLabel(%s) = %s", (stars, text) => {
    expect(starsLabel(stars)).toBe(text);
  });

  it.each([
    [0, "NONE"],
    [1, "REGIONAL"],
    [3, "REGIONAL"],
    [4, "CONTINENTAL"],
    [6, "CONTINENTAL"],
    [7, "GLOBAL"],
    [10, "GLOBAL"]
  ])("tierOfStars(%s) = %s (tier boundaries)", (stars, tier) => {
    expect(tierOfStars(stars)).toBe(tier);
  });

  it("badge: no stars yet without a tier when 0 or unknown", () => {
    expect(starsView(0, "NONE")).toMatchObject({ text: "no stars yet", tierLabel: null, tier: "NONE" });
    expect(starsView(null, null)).toMatchObject({ text: "no stars yet", tierLabel: null });
    expect(starsView(undefined, undefined).label).toBe("Standing: no stars yet");
  });

  it("badge: stars with the tier, an unknown or missing tier derived from the stars", () => {
    expect(starsView(3, "REGIONAL")).toMatchObject({ text: "★ 3", tierLabel: "Regional", label: "Standing: 3 stars, Regional tier" });
    expect(starsView(5, null)).toMatchObject({ tier: "CONTINENTAL", tierLabel: "Continental" });
    expect(starsView(8, "GALACTIC")).toMatchObject({ tier: "GLOBAL" });
  });

  it("next threshold in words, with what is missing (never negative), and the top level", () => {
    expect(nextThresholdText({ stars: 3, threshold: 50_000 }, 21_000)).toBe("3 stars at a 7-day average of 50,000 cash per day (29,000 to go).");
    expect(nextThresholdText({ stars: 1, threshold: 5_000 }, -2_000)).toBe("1 star at a 7-day average of 5,000 cash per day (7,000 to go).");
    expect(nextThresholdText({ stars: 1, threshold: 5_000 }, 9_000)).toContain("(0 to go)");
    expect(nextThresholdText(null, 4_000_000)).toBe("You have reached the highest star level.");
  });
});

describe("trend arrow", () => {
  it("up when the position number went down, down when it went up, = when equal", () => {
    expect(trendOf(3, 5)).toMatchObject({ direction: "up", places: 2, arrow: "▲ 2", label: "up 2 places over 7 days" });
    expect(trendOf(6, 5)).toMatchObject({ direction: "down", places: 1, arrow: "▼ 1", label: "down 1 place over 7 days" });
    expect(trendOf(4, 4)).toMatchObject({ direction: "same", arrow: "=" });
  });

  it("no arrow when the previous (or current) position is null", () => {
    expect(trendOf(3, null)).toMatchObject({ direction: "none", arrow: "", label: "" });
    expect(trendOf(null, 3).direction).toBe("none");
    expect(trendOf(undefined, undefined).direction).toBe("none");
  });

  it("previous position of Home's trend: the oldest of at least two positions", () => {
    expect(previousPositionOf(null)).toBeNull();
    expect(previousPositionOf([])).toBeNull();
    expect(previousPositionOf([{ position: 4 }])).toBeNull();
    expect(previousPositionOf([{ position: 9 }, { position: 6 }, { position: 4 }])).toBe(9);
    expect(previousPositionOf([{ position: null }, { position: 4 }])).toBeNull();
  });

  it.each([
    [1, "1st"],
    [2, "2nd"],
    [3, "3rd"],
    [4, "4th"],
    [11, "11th"],
    [12, "12th"],
    [13, "13th"],
    [21, "21st"],
    [112, "112th"],
    [123, "123rd"]
  ])("ordinal(%s) = %s", (n, text) => {
    expect(ordinal(n)).toBe(text);
  });
});

describe("7-day strip scaling", () => {
  it("only gains: baseline at the bottom, the largest value fills the height", () => {
    const layout = stripLayout([
      { gameDay: "a", bar: 50 },
      { gameDay: "b", bar: 100 }
    ]);
    expect(layout.baselinePct).toBe(0);
    expect(layout.bars[0]).toMatchObject({ bottomPct: 0, heightPct: 50, tone: "gain", missing: false });
    expect(layout.bars[1]).toMatchObject({ heightPct: 100 });
  });

  it("only losses: baseline at the top, bars hang below it", () => {
    const layout = stripLayout([{ gameDay: "a", bar: -40 }, { gameDay: "b", bar: -80 }]);
    expect(layout.baselinePct).toBe(100);
    expect(layout.bars[0]).toMatchObject({ bottomPct: 50, heightPct: 50, tone: "loss" });
    expect(layout.bars[1]).toMatchObject({ bottomPct: 0, heightPct: 100 });
  });

  it("gains and losses: baseline at maxNegative / range, one scale for both", () => {
    const layout = stripLayout([{ gameDay: "a", bar: 75 }, { gameDay: "b", bar: -25 }]);
    expect(layout.baselinePct).toBe(25);
    expect(layout.bars[0]).toMatchObject({ bottomPct: 25, heightPct: 75 });
    expect(layout.bars[1]).toMatchObject({ bottomPct: 0, heightPct: 25 });
  });

  it("markers share the bars' scale and widen it", () => {
    const layout = stripLayout([{ gameDay: "a", bar: 50, marker: 100 }, { gameDay: "b", bar: 25, marker: null }]);
    expect(layout.bars[0]).toMatchObject({ heightPct: 50, markerPct: 100 });
    expect(layout.bars[1]?.markerPct).toBeNull();
  });

  it("a missing day is drawn as missing and keeps its marker", () => {
    const layout = stripLayout([{ gameDay: "a", bar: null, marker: 20 }, { gameDay: "b", bar: 40 }]);
    expect(layout.bars[0]).toMatchObject({ missing: true, heightPct: 0, markerPct: 50 });
  });

  it("all zero or all missing: a flat strip, no division by zero", () => {
    const zero = stripLayout([{ gameDay: "a", bar: 0 }, { gameDay: "b", bar: null }]);
    expect(zero.baselinePct).toBe(0);
    expect(zero.bars[0]).toMatchObject({ heightPct: 0, tone: "even" });
    expect(stripLayout([]).bars).toEqual([]);
  });

  it("describes the whole strip in words", () => {
    expect(stripDescription([{ gameDay: "2066-09-10", bar: 12_000, marker: 15_000 }, { gameDay: "2066-09-11", bar: null }])).toBe(
      "Structural profit over 2 game days: 2066-09-10 +12,000 cash (flown +15,000); 2066-09-11 no result."
    );
    expect(stripDescription([])).toBe("No game day results yet.");
    expect(averageText(-4_500)).toBe("−4,500 cash per day");
  });
});

describe("ranking paging and own row", () => {
  it.each([
    [0, 1],
    [1, 1],
    [50, 1],
    [51, 2],
    [120, 3]
  ])("%s players → %s pages of 50", (players, pages) => {
    expect(pageCount(players, 50)).toBe(pages);
  });

  it("page navigation at the first, a middle and the last page", () => {
    expect(pageNav({ page: 0, players: 120, pageSize: 50 })).toEqual({ current: 1, total: 3, hasPrevious: false, hasNext: true });
    expect(pageNav({ page: 1, players: 120, pageSize: 50 })).toMatchObject({ hasPrevious: true, hasNext: true });
    expect(pageNav({ page: 2, players: 120, pageSize: 50 })).toMatchObject({ current: 3, hasNext: false });
  });

  it("own row: on the page, pinned when off it, nowhere when me is null", () => {
    const entries = [entry(1), entry(2), entry(3)];
    expect(ownRow(entries, entry(2))).toEqual({ kind: "on-page", playerId: "p-2" });
    expect(ownRow(entries, entry(77))).toEqual({ kind: "pinned", entry: entry(77) });
    expect(ownRow(entries, null)).toEqual({ kind: "none" });
  });
});

describe("allocation rules (step 10, cap 300, pool)", () => {
  it("the most allocatable is the smaller of pool and room under the cap, in steps", () => {
    const state = points({ unallocated: 155 });
    expect(maxAllocatable(state, "COMFORT")).toBe(150); // pool 155 → 150
    expect(maxAllocatable(state, "VALUE_FOR_MONEY")).toBe(150); // room 180
    expect(maxAllocatable(points({ unallocated: 500 }), "VALUE_FOR_MONEY")).toBe(180); // room 300 − 120
    expect(maxAllocatable(state, "RELIABILITY")).toBe(0); // at the cap
    expect(maxAllocatable(points({ unallocated: 5 }), "COMFORT")).toBe(0);
  });

  it.each([
    ["", "Enter a number of points."],
    ["0", "Enter a whole number of points above 0."],
    ["-10", "Enter a whole number of points above 0."],
    ["12.5", "Enter a whole number of points above 0."],
    ["15", "Points go in steps of 10."],
    ["160", "You have 150 unallocated points."],
    ["10", null],
    ["150", null]
  ])("COMFORT %j → %s", (text, error) => {
    expect(allocationError(text, points(), "COMFORT")).toBe(error);
  });

  it("refuses to pass the cap, and says when it is reached", () => {
    const state = points({ unallocated: 500 });
    expect(allocationError("180", state, "VALUE_FOR_MONEY")).toBeNull(); // 120 + 180 = 300
    expect(allocationError("190", state, "VALUE_FOR_MONEY")).toBe("At most 180 more points fit (cap 300).");
    expect(allocationError("10", state, "RELIABILITY")).toBe("This characteristic already has the maximum of 300 points.");
  });

  it("cap share for the meter, clamped", () => {
    expect(capShare(0, 300)).toBe(0);
    expect(capShare(150, 300)).toBe(0.5);
    expect(capShare(400, 300)).toBe(1);
    expect(capShare(10, 0)).toBe(0);
  });
});
