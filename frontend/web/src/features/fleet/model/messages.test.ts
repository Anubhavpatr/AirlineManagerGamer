import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { FLEET_ERRORS } from "../api/fleetApi";
import { ageBandText, cancelReasonText, errorMessage, FLEET_ERROR_MESSAGES, haulClass, runwayText, wearLevel } from "./messages";

describe("fleet messages", () => {
  it("has a plain sentence for every fleet.* code of the contract", () => {
    const codes = Object.values(FLEET_ERRORS);
    expect(codes).toHaveLength(18); // round 11: fleet.invalid_quantity, fleet.order_not_found
    for (const code of codes) {
      const message = errorMessage(new ApiError(409, code, "server detail"));
      expect(message, code).not.toBe("server detail");
      expect(message, code).toBe(FLEET_ERROR_MESSAGES[code]);
    }
  });

  it("names the cause for the codes players meet most", () => {
    expect(errorMessage(new ApiError(409, "fleet.out_of_range", "x"))).toBe("This route is longer than the aircraft can fly.");
    expect(errorMessage(new ApiError(409, "fleet.runway_too_short", "x"))).toMatch(/runway/);
    expect(errorMessage(new ApiError(409, "fleet.weekly_hours_exceeded", "x"))).toMatch(/Lower the weekly rotations/);
    expect(errorMessage(new ApiError(400, "fleet.invalid_cabin", "x"))).toMatch(/do not fit the cabin/);
  });

  it("falls back to the server's detail for unknown codes, and words an unreachable server", () => {
    expect(errorMessage(new ApiError(500, "http.500", "Boom"))).toBe("Boom");
    expect(errorMessage(new ApiError(0, "network.unreachable", "x"))).toMatch(/could not be reached/);
  });

  it("words cancel reasons, wear levels, age bands, haul class and runway needs", () => {
    expect(cancelReasonText("wallet.insufficient_funds")).toBe("Not enough cash to pay for the aircraft.");
    expect(cancelReasonText(null)).toBe("The order was cancelled.");
    expect(cancelReasonText("something.new")).toBe("The order was cancelled.");
    expect([0, 49, 50, 79, 80, 99, 100].map(wearLevel)).toEqual(["good", "good", "fair", "fair", "high", "high", "grounded"]);
    expect(ageBandText(2)).toBe("Young (band 2 of 5)");
    expect(ageBandText(5)).toBe("Old (band 5 of 5)");
    expect(haulClass({ rangeKm: 2_999 })).toBe("Short-haul");
    expect(haulClass({ rangeKm: 3_000 })).toBe("Medium-haul");
    expect(haulClass({ rangeKm: 7_000 })).toBe("Long-haul");
    expect(runwayText({ category: 1 })).toBe("Lands on any runway");
    expect(runwayText({ category: 6 })).toBe("Needs runway category 6 or higher at both airports");
  });
});
