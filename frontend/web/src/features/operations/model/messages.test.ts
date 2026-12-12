import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { OPERATIONS_ERRORS } from "../api/operationsApi";
import { ageText, errorMessage, isStudySettled, studyCancelText } from "./messages";
import { profitTone, signedAmount } from "./profit";

describe("operations messages", () => {
  it.each(Object.values(OPERATIONS_ERRORS))("has its own words for %s", (code) => {
    expect(errorMessage(new ApiError(400, code, "server detail"))).not.toBe("server detail");
  });

  it("says when the next change is possible for the cooldown, and falls back to the server's detail for unknown codes", () => {
    expect(errorMessage(new ApiError(409, "operations.fare_change_cooldown", "x"))).toMatch(/Wait until the next change/);
    expect(errorMessage(new ApiError(400, "operations.something_new", "server detail"))).toBe("server detail");
  });

  it("knows when a study has settled", () => {
    expect(isStudySettled("PENDING_PAYMENT")).toBe(false);
    expect(isStudySettled("COMPLETED")).toBe(true);
    expect(isStudySettled("CANCELLED")).toBe(true);
  });

  it("explains cancel reasons and ages", () => {
    expect(studyCancelText("wallet.insufficient_funds")).toBe("Not enough cash to pay the fee.");
    expect(studyCancelText(undefined)).toMatch(/cancelled/);
    expect(ageText(0)).toBe("taken today (game time)");
    expect(ageText(1)).toBe("taken 1 game day ago");
    expect(ageText(4)).toBe("taken 4 game days ago");
  });

  it("signs amounts with a real minus sign and picks a tone", () => {
    expect(signedAmount(12_000)).toBe("+12,000");
    expect(signedAmount(-3_500)).toBe("−3,500");
    expect(signedAmount(0)).toBe("0");
    expect([profitTone(1), profitTone(-1), profitTone(0)]).toEqual(["gain", "loss", "even"]);
  });
});
