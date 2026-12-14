import { describe, expect, it } from "vitest";
import { HomeDashboardV1Schema, HomeStandingSchema } from "./homeApi";

/** Round 9 (brief B6): the additive `standing` block and `operations.lastSevenDays`, every field null-tolerant. */
const base = {
  player: null,
  airline: null,
  wallet: null,
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};
const operations = { gameDay: "2066-09-11", revenue: 10, costs: 5, profit: 5, unpaid: false };
const fullStanding = {
  stars: 3,
  tier: "REGIONAL",
  sevenDayAverage: 52_000,
  gameDay: "2066-09-11",
  position: 3,
  players: 120,
  positions: [
    { gameDay: "2066-09-05", position: 9 },
    { gameDay: "2066-09-11", position: 3 }
  ]
};

describe("Home standing block", () => {
  it.each([
    ["absent", base],
    ["null", { ...base, standing: null }],
    ["full", { ...base, standing: fullStanding }],
    ["before the first ranking (position and players null, no positions)", { ...base, standing: { ...fullStanding, position: null, players: null, positions: [] } }],
    ["every field null", { ...base, standing: { stars: null, tier: null, sevenDayAverage: null, gameDay: null, position: null, players: null, positions: null } }],
    ["empty object", { ...base, standing: {} }],
    ["an unknown tier (derived from the stars on screen)", { ...base, standing: { ...fullStanding, tier: "GALACTIC" } }]
  ])("parses %s", (_name, sample) => {
    expect(HomeDashboardV1Schema.safeParse(sample).success).toBe(true);
  });

  it.each([
    ["stars above 10", { ...fullStanding, stars: 11 }],
    ["position 0", { ...fullStanding, position: 0 }],
    ["fractional average", { ...fullStanding, sevenDayAverage: 1.5 }],
    ["positions not a list", { ...fullStanding, positions: 3 }]
  ])("rejects %s", (_name, sample) => {
    expect(HomeStandingSchema.safeParse(sample).success).toBe(false);
  });
});

describe("Home operations.lastSevenDays", () => {
  it.each([
    ["absent", operations],
    ["null", { ...operations, lastSevenDays: null }],
    ["empty", { ...operations, lastSevenDays: [] }],
    ["with values", { ...operations, lastSevenDays: [{ gameDay: "2066-09-11", profit: 5, structuralProfit: 2 }] }],
    ["structuralProfit null (round 7/8 event)", { ...operations, lastSevenDays: [{ gameDay: "2066-09-11", profit: -300, structuralProfit: null }] }],
    ["profit absent", { ...operations, lastSevenDays: [{ gameDay: "2066-09-11" }] }]
  ])("parses %s", (_name, ops) => {
    expect(HomeDashboardV1Schema.safeParse({ ...base, operations: ops }).success).toBe(true);
  });

  it("rejects a day without gameDay or with a fractional amount", () => {
    expect(HomeDashboardV1Schema.safeParse({ ...base, operations: { ...operations, lastSevenDays: [{ profit: 5 }] } }).success).toBe(false);
    expect(HomeDashboardV1Schema.safeParse({ ...base, operations: { ...operations, lastSevenDays: [{ gameDay: "d", structuralProfit: 0.5 }] } }).success).toBe(false);
  });
});
