import { describe, expect, it } from "vitest";
import { HomeFleetSchema, HomeOperationsSchema } from "./homeApi";
import { fleetCaption } from "../ui/ActionDock";

describe("Home fleet (round 6: onOrder)", () => {
  it("accepts the counts with and without onOrder, and rejects a negative or fractional onOrder", () => {
    expect(HomeFleetSchema.safeParse({ aircraft: 3, unassigned: 1, onOrder: 2 }).success).toBe(true);
    expect(HomeFleetSchema.safeParse({ aircraft: 3, unassigned: 1 }).success).toBe(true);
    expect(HomeFleetSchema.safeParse({ aircraft: 3, unassigned: 1, onOrder: -1 }).success).toBe(false);
    expect(HomeFleetSchema.safeParse({ aircraft: 3, unassigned: 1, onOrder: 1.5 }).success).toBe(false);
  });

  it("words the caption, leaving out parts at 0 or absent", () => {
    expect(fleetCaption({ aircraft: 0, unassigned: 0, onOrder: 1 })).toEqual({ text: "0 · 1 on order", label: "0 aircraft, 1 on order" });
    expect(fleetCaption({ aircraft: 3, unassigned: 1 })).toEqual({ text: "3 · 1 idle", label: "3 aircraft, 1 unassigned" });
  });
});

describe("Home operations (round 7: the daily result)", () => {
  it("accepts a settled day and an unpaid day, where home-view sends revenue and costs as null", () => {
    expect(HomeOperationsSchema.safeParse({ gameDay: "2066-09-11", revenue: 500_000, costs: 375_000, profit: 125_000, unpaid: false }).success).toBe(true);
    expect(HomeOperationsSchema.safeParse({ gameDay: "2066-09-12", revenue: null, costs: null, profit: -40_000, unpaid: true }).success).toBe(true);
    expect(HomeOperationsSchema.safeParse({ gameDay: "2066-09-12", revenue: null, costs: null, profit: 1.5, unpaid: true }).success).toBe(false);
  });
});
