import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { characteristics } from "../testing/fixtures";
import { bonusText, cooldownFrom, costEffectText, researchShare, signedLevel, signedPercent, spendingCooldownText, spendingError, valueTone } from "./characteristics";

const bonuses = characteristics().bonuses;

describe("value colour rule", () => {
  it.each([
    [0, "poor"],
    [399, "poor"],
    [399.4, "poor"],
    [400, "average"],
    [500, "average"],
    [599, "average"],
    [600, "good"],
    [1000, "good"]
  ])("%s → %s", (value, tone) => {
    expect(valueTone(value)).toBe(tone);
  });
});

describe("bonus in words", () => {
  it("demand bonuses with their scope, signed, up to 2 decimals", () => {
    expect(bonusText("VALUE_FOR_MONEY", bonuses)).toBe("+2.24 % economy demand on routes under 3,000 km.");
    expect(bonusText("COMFORT", bonuses)).toBe("−2.4 % business and first demand.");
    expect(bonusText("ONBOARD_EXPERIENCE", bonuses)).toBe("+0.96 % demand on routes of 3,000 km or more.");
  });

  it("no effect at 0 (value 500), extras in cash, safety without a bonus", () => {
    expect(bonusText("RELIABILITY", bonuses)).toBe("No effect on economy and business demand.");
    expect(bonusText("EXTRAS", bonuses)).toBe("+2 cash extra per passenger and leg.");
    expect(bonusText("EXTRAS", { ...bonuses, extrasPerPassenger: 0 })).toBe("No extra revenue (it starts above 500).");
    expect(bonusText("SAFETY", bonuses)).toBe("No bonus yet.");
  });

  it("at the bounds: ±max", () => {
    expect(bonusText("COMFORT", { ...bonuses, premiumPercent: 10 })).toBe("+10 % business and first demand.");
    expect(bonusText("VALUE_FOR_MONEY", { ...bonuses, economyShortHaulPercent: -8 })).toBe("−8 % economy demand on routes under 3,000 km.");
  });

  it("signed percent and cost effect", () => {
    expect(signedPercent(1.255)).toBe("+1.26 %");
    expect(signedPercent(0)).toBe("0 %");
    expect(costEffectText(0)).toBe("Flight costs unchanged");
    expect(costEffectText(-5)).toBe("Flight costs −5 %");
    expect(costEffectText(2.5)).toBe("Flight costs +2.5 %");
  });
});

describe("research points share", () => {
  it("points and their share of the value, capped at 100 %", () => {
    expect(researchShare(640, 120)).toEqual({ points: 120, share: 0.1875, text: "120 from research points (19 %)" });
    expect(researchShare(500, 0)).toMatchObject({ share: 0, text: "No research points" });
    expect(researchShare(0, 60)).toMatchObject({ share: 0 });
    expect(researchShare(100, 300)?.share).toBe(1);
    expect(researchShare(500, undefined)).toBeNull();
  });
});

describe("spending level", () => {
  it.each([
    ["-500", null],
    ["500", null],
    ["0", null],
    ["-501", "Between −500 and +500."],
    ["501", "Between −500 and +500."],
    ["1.5", "Enter a whole number."],
    ["abc", "Enter a whole number."],
    ["", "Enter a level."]
  ])("%j → %s", (text, error) => {
    expect(spendingError(text)).toBe(error);
  });

  it("signed level, cooldown in game time, and changeableAt from the 409", () => {
    expect(signedLevel(-100)).toBe("−100");
    expect(signedLevel(250)).toBe("+250");
    expect(spendingCooldownText("2066-09-13T00:00:00Z")).toBe("Next change possible at 12:00 AM Mon 13/09/2066 (game time).");
    expect(cooldownFrom(new ApiError(409, "operations.spending_change_cooldown", "x", { changeableAt: "2066-09-13T00:00:00Z" }))).toBe("2066-09-13T00:00:00Z");
    expect(cooldownFrom(new ApiError(409, "operations.spending_change_cooldown", "x"))).toBeNull();
    expect(cooldownFrom(new ApiError(409, "operations.spending_change_cooldown", "x", { changeableAt: 5 }))).toBeNull();
    expect(cooldownFrom(new ApiError(400, "operations.spending_out_of_range", "x", { changeableAt: "2066" }))).toBeNull();
  });
});
