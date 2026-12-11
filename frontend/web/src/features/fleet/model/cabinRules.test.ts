import { describe, expect, it } from "vitest";
import { cabinProblem, classCap, defaultCabin, fillWithEconomy, maxSeats, unitsLeft, unitsUsed, withSeats } from "./cabinRules";

const limits = { cabinUnits: 180, maxBusiness: 30, maxFirst: 12 };

describe("cabin rule (economy + 2·business + 3·first <= cabinUnits)", () => {
  it("counts premium seats as more cabin space", () => {
    expect(unitsUsed({ economy: 10, business: 10, first: 10 })).toBe(60);
    expect(unitsLeft({ economy: 100, business: 20, first: 10 }, limits)).toBe(180 - 170);
  });

  it("accepts a layout that uses the cabin exactly", () => {
    expect(cabinProblem({ economy: 180, business: 0, first: 0 }, limits)).toBeNull();
    expect(cabinProblem({ economy: 84, business: 30, first: 12 }, limits)).toBeNull(); // 84 + 60 + 36 = 180
  });

  it("rejects one unit too many", () => {
    expect(cabinProblem({ economy: 181, business: 0, first: 0 }, limits)).toBe("The seats need 1 more cabin unit than this model has.");
    expect(cabinProblem({ economy: 85, business: 30, first: 12 }, limits)).toMatch(/1 more cabin unit/);
  });

  it("enforces the class caps at their boundary", () => {
    expect(cabinProblem({ economy: 0, business: 30, first: 0 }, limits)).toBeNull();
    expect(cabinProblem({ economy: 0, business: 31, first: 0 }, limits)).toBe("This model takes at most 30 Business seats.");
    expect(cabinProblem({ economy: 0, business: 0, first: 12 }, limits)).toBeNull();
    expect(cabinProblem({ economy: 0, business: 0, first: 13 }, limits)).toBe("This model takes at most 12 First seats.");
  });

  it("needs at least one seat, and no negative or fractional counts", () => {
    expect(cabinProblem({ economy: 0, business: 0, first: 0 }, limits)).toBe("Add at least one seat.");
    expect(cabinProblem({ economy: 1, business: 0, first: 0 }, limits)).toBeNull();
    expect(cabinProblem({ economy: -1, business: 2, first: 0 }, limits)).toMatch(/whole numbers/);
    expect(cabinProblem({ economy: 1.5, business: 0, first: 0 }, limits)).toMatch(/whole numbers/);
  });

  it("gives each slider its own scale and the room left by the other classes", () => {
    expect(classCap("economy", limits)).toBe(180);
    expect(classCap("business", limits)).toBe(30);
    expect(classCap("business", { cabinUnits: 40, maxBusiness: 30, maxFirst: 12 })).toBe(20); // space, not the class cap
    expect(maxSeats("first", { economy: 170, business: 0, first: 0 }, limits)).toBe(3); // 10 units → 3 First
    expect(maxSeats("business", { economy: 180, business: 0, first: 0 }, limits)).toBe(0);
  });

  it("clamps a slider change so the layout always stays valid", () => {
    const full = defaultCabin(limits);
    expect(withSeats(full, "business", 10, limits)).toEqual({ economy: 180, business: 0, first: 0 });
    const room = { economy: 150, business: 0, first: 0 };
    expect(withSeats(room, "business", 99, limits)).toEqual({ economy: 150, business: 15, first: 0 });
    expect(withSeats(room, "first", -3, limits)).toEqual({ economy: 150, business: 0, first: 0 });
    expect(fillWithEconomy({ economy: 0, business: 30, first: 12 }, limits)).toEqual({ economy: 84, business: 30, first: 12 });
  });
});
