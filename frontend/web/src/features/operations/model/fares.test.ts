import { describe, expect, it } from "vitest";
import { cooldownText, draftErrors, fareBounds, fareError, faresChangeable, faresOf, gameNowAt, realTimeOf, sameFares } from "./fares";

const reference = { economy: 540, business: 1404, first: 2430 };

describe("fare bounds (ref / 2 .. 2 × ref, rounded inwards)", () => {
  it("halves and doubles an even reference", () => {
    expect(fareBounds(540)).toEqual({ min: 270, max: 1080 });
  });
  it("rounds the lower bound up for an odd reference", () => {
    expect(fareBounds(101)).toEqual({ min: 51, max: 202 });
  });

  it.each([
    ["270", null],
    ["1080", null],
    ["540", null],
    ["269", "Between 270 and 1,080."],
    ["1081", "Between 270 and 1,080."],
    ["", "Enter a fare."],
    ["  ", "Enter a fare."],
    ["300.5", "Enter a whole amount."],
    ["abc", "Enter a whole amount."]
  ])("fare %j against reference 540: %s", (text, error) => {
    expect(fareError(text, 540)).toBe(error);
  });

  it("collects the errors per class and only turns a fully valid draft into fares", () => {
    const draft = { economy: "600", business: "100", first: "2430" };
    expect(draftErrors(draft, reference)).toEqual({ business: "Between 702 and 2,808." });
    expect(faresOf(draft, reference)).toBeNull();
    expect(faresOf({ ...draft, business: "1500" }, reference)).toEqual({ economy: 600, business: 1500, first: 2430 });
  });

  it("compares fares class by class", () => {
    expect(sameFares(reference, { ...reference })).toBe(true);
    expect(sameFares(reference, { ...reference, first: 2431 })).toBe(false);
  });
});

describe("fare cooldown", () => {
  const at = "2066-09-13T00:00:00Z";

  it("is changeable without a lock, or when the game clock is unknown", () => {
    expect(faresChangeable(null, new Date("2066-09-12T10:00:00Z"))).toBe(true);
    expect(faresChangeable(at, null)).toBe(true);
  });

  it("is locked before the instant and changeable from it", () => {
    expect(faresChangeable(at, new Date("2066-09-12T23:59:59Z"))).toBe(false);
    expect(faresChangeable(at, new Date(at))).toBe(true);
  });

  it("names the next possible change in game time", () => {
    expect(cooldownText(at)).toBe("Next fare change possible at 12:00 AM Mon 13/09/2066 (game time).");
  });

  it("converts between game time and real time with the clock's speed", () => {
    const clock = { now: "2066-09-12T23:00:00Z", speed: 60, receivedAt: 1_000_000 };
    expect(gameNowAt(clock, 1_000_000 + 30_000)?.toISOString()).toBe("2066-09-12T23:30:00.000Z");
    expect(realTimeOf(clock, at)).toBe(1_000_000 + 60_000); // one game hour at 60× is one real minute
    expect(realTimeOf(null, at)).toBeNull();
    expect(realTimeOf(clock, null)).toBeNull();
    expect(gameNowAt(null, 0)).toBeNull();
  });
});
