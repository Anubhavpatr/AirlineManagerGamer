import { describe, expect, it } from "vitest";
import { barShares, offerLevel } from "./offerLevel";

describe("offerLevel (offer against demand, decision 6)", () => {
  it.each([
    // [demand, offer, level]
    [100, 101, "over"], // one seat more than demand
    [99.9, 100, "over"],
    [100, 100, "healthy"], // demand equals offer
    [105, 100, "healthy"],
    [110, 100, "healthy"], // exactly 10 % above offer
    [110.01, 100, "unmet"], // just over 10 %
    [200, 100, "unmet"],
    [5, 0, "unmet"], // demand, no seats
    [0, 50, "over"], // seats, no demand
    [0, 0, "none"]
  ] as const)("demand %s against offer %s is %s", (demand, offer, level) => {
    expect(offerLevel(demand, offer)).toBe(level);
  });
});

describe("barShares", () => {
  it("scales both bars to the larger figure", () => {
    expect(barShares(50, 100)).toEqual({ demand: 0.5, offer: 1 });
    expect(barShares(200, 100)).toEqual({ demand: 1, offer: 0.5 });
  });
  it("draws nothing when both are 0", () => {
    expect(barShares(0, 0)).toEqual({ demand: 0, offer: 0 });
  });
});
