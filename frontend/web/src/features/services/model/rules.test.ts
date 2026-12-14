import { describe, expect, it } from "vitest";
import { catalogue, serviceState } from "../testing/fixtures";
import {
  costPerPassengerText,
  currentChoice,
  effectText,
  isChangeable,
  isSettingLocked,
  nonZeroPoints,
  pendingText,
  servicesByGroup,
  settingEffect,
  settingLabel
} from "./rules";

const entry = (id: string) => catalogue().find((e) => e.serviceId === id)!;

describe("settingEffect (the per-setting preview, S-a)", () => {
  // Every service at −2, 0 and +2, against the frozen table.
  for (const e of catalogue()) {
    it(`${e.serviceId} at −2, 0, +2`, () => {
      expect(settingEffect(e, 0)).toEqual({ points: {}, costPerPassenger: 0 });
      expect(settingEffect(e, 2)).toEqual({ points: { [e.mainCharacteristic]: 2 * e.mainPerStep, VALUE_FOR_MONEY: -2 * e.counterPerStep }, costPerPassenger: 2 * e.costPerStep });
      expect(settingEffect(e, -2)).toEqual({ points: { [e.mainCharacteristic]: -2 * e.mainPerStep, VALUE_FOR_MONEY: 2 * e.counterPerStep }, costPerPassenger: -2 * e.costPerStep });
    });
  }

  it("LOUNGES +1: Comfort +14, Value for money −7, +2 cash per passenger", () => {
    expect(settingEffect(entry("LOUNGES"), 1)).toEqual({ points: { COMFORT: 14, VALUE_FOR_MONEY: -7 }, costPerPassenger: 2 });
    expect(effectText(settingEffect(entry("LOUNGES"), 1))).toBe("Value for money −7, Comfort +14, +2 cash per passenger");
  });

  it("a budget setting saves money and raises value for money", () => {
    expect(effectText(settingEffect(entry("DESKS"), -1))).toBe("Value for money +6, Reliability −12, −1 cash per passenger");
  });

  it("main and counterweight on the same characteristic add up (and cancel at 0)", () => {
    const same = { ...entry("DESKS"), mainCharacteristic: "VALUE_FOR_MONEY" as const, mainPerStep: 6, counterPerStep: 6, costPerStep: 0 };
    expect(settingEffect(same, 2)).toEqual({ points: {}, costPerPassenger: 0 });
    expect(effectText(settingEffect(same, 2))).toBe("No change");
  });

  it("0 reads as no change", () => {
    expect(effectText(settingEffect(entry("CLUB"), 0))).toBe("No change");
  });
});

describe("locks, pending, cooldown", () => {
  it("±2 are locked without their research, ±1 and 0 never", () => {
    const none = serviceState("LOUNGES");
    expect([-2, -1, 0, 1, 2].map((s) => isSettingLocked(none, s))).toEqual([true, false, false, false, true]);
    const premium = serviceState("LOUNGES", { premiumUnlocked: true });
    expect([-2, 2].map((s) => isSettingLocked(premium, s))).toEqual([true, false]);
    const budget = serviceState("LOUNGES", { budgetUnlocked: true });
    expect([-2, 2].map((s) => isSettingLocked(budget, s))).toEqual([false, true]);
  });

  it("the choice starts at the pending setting, else today's", () => {
    expect(currentChoice({ setting: 0, nextSetting: null })).toBe(0);
    expect(currentChoice({ setting: 0, nextSetting: 1 })).toBe(1);
    expect(currentChoice({ setting: 1, nextSetting: 0 })).toBe(0);
  });

  it("pending text with a game date, an instant or no date", () => {
    expect(pendingText({ nextSetting: null, effectiveFrom: null })).toBeNull();
    expect(pendingText({ nextSetting: 1, effectiveFrom: "2066-12-13" })).toBe("From 13/12/2066: +1 Premium.");
    expect(pendingText({ nextSetting: -1, effectiveFrom: null })).toBe("From the next game day: −1 Budget.");
    expect(pendingText({ nextSetting: 2, effectiveFrom: "2066-12-13T00:00:00Z" })).toMatch(/^From .*2066: \+2 Premium\+\.$/);
  });

  it("changeable when there is no lock, no clock, or game time has reached it", () => {
    const at = "2066-12-13T00:00:00Z";
    expect(isChangeable(null, new Date("2066-12-12T10:00:00Z"))).toBe(true);
    expect(isChangeable(at, null)).toBe(true);
    expect(isChangeable(at, new Date("2066-12-12T23:59:00Z"))).toBe(false);
    expect(isChangeable(at, new Date("2066-12-13T00:00:00Z"))).toBe(true);
  });
});

describe("labels and grouping", () => {
  it("labels the five settings", () => {
    expect([-2, -1, 0, 1, 2].map(settingLabel)).toEqual(["−2 Budget+", "−1 Budget", "0 Standard", "+1 Premium", "+2 Premium+"]);
  });

  it("cost per passenger in words", () => {
    expect(costPerPassengerText(0)).toBe("no extra cost");
    expect(costPerPassengerText(3)).toBe("+3 cash per passenger");
    expect(costPerPassengerText(-2)).toBe("−2 cash per passenger");
  });

  it("groups in page order, unknown groups last, services in server order", () => {
    const list = [serviceState("CLUB"), serviceState("DESKS"), { ...serviceState("X"), serviceId: "CARGO_X", group: "CARGO" }, serviceState("SEAT_PITCH"), serviceState("LOUNGES")];
    expect(servicesByGroup(list).map((g) => [g.group, g.services.map((s) => s.serviceId)])).toEqual([
      ["GROUND", ["DESKS", "LOUNGES"]],
      ["CABIN", ["SEAT_PITCH"]],
      ["PARTNERS", ["CLUB"]],
      ["CARGO", ["CARGO_X"]]
    ]);
  });

  it("totals: only the non-zero characteristics", () => {
    expect(nonZeroPoints({ VALUE_FOR_MONEY: -7, COMFORT: 14, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 0 })).toEqual([
      { characteristic: "VALUE_FOR_MONEY", points: -7 },
      { characteristic: "COMFORT", points: 14 }
    ]);
  });
});
