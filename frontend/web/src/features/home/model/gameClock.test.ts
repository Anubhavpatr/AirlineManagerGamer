import { describe, expect, it } from "vitest";
import { formatGameTime, gameTimeAt } from "./gameClock";

describe("gameClock", () => {
  it("advances speed times faster than real time", () => {
    expect(gameTimeAt("2066-12-09T05:26:00Z", 60, 1000).toISOString()).toBe("2066-12-09T05:27:00.000Z");
  });

  it("formats as time, weekday and dd/mm/yyyy in UTC", () => {
    expect(formatGameTime(new Date("2066-12-09T05:26:00Z"))).toBe("05:26 AM Thu 09/12/2066");
  });
});
