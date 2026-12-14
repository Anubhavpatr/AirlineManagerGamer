import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { STAFF_ERRORS } from "../api/staffApi";
import { emptyStaff, hiring, staff } from "../testing/fixtures";
import { errorMessage } from "./messages";
import {
  agencyShareOfPayroll,
  formatShare,
  hasNoStaff,
  hireDraftError,
  hiringCostOf,
  hiringStatusText,
  hiringTone,
  isHiringSettled,
  retireDraftError,
  savedPerDayIfAllPermanent
} from "./workforce";

const wages = { agencyPerDay: 120, permanentPerDay: 60, hiringCost: 300 };

describe("saved per day if all were permanent: agency × (agency wage − permanent wage)", () => {
  it("is 0 with no agency workers", () => {
    expect(savedPerDayIfAllPermanent(0, wages)).toBe(0);
  });

  it("saves the whole difference when all workers are agency", () => {
    expect(savedPerDayIfAllPermanent(40, wages)).toBe(2_400); // 40 × 60
    expect(savedPerDayIfAllPermanent(1, wages)).toBe(60);
  });

  it("never goes below 0, and is unknown without wages", () => {
    expect(savedPerDayIfAllPermanent(10, { agencyPerDay: 50, permanentPerDay: 60 })).toBe(0);
    expect(savedPerDayIfAllPermanent(10, null)).toBeNull();
    expect(savedPerDayIfAllPermanent(10, undefined)).toBeNull();
  });
});

describe("agency share of the payroll", () => {
  it("is 100 % with only agency workers, 0 with none, 0 for an empty payroll", () => {
    expect(agencyShareOfPayroll(40, 4_800, wages)).toBe(1);
    expect(agencyShareOfPayroll(0, 1_200, wages)).toBe(0);
    expect(agencyShareOfPayroll(0, 0, wages)).toBe(0);
    expect(formatShare(agencyShareOfPayroll(30, 30 * 120 + 10 * 60, wages)!)).toBe("86 %");
    expect(agencyShareOfPayroll(30, 4_200, null)).toBeNull();
  });
});

describe("hire and retire bounds", () => {
  it("hire: 1..agency, a whole number, not while a hiring is pending", () => {
    expect(hireDraftError("1", 40, false)).toBeNull();
    expect(hireDraftError("40", 40, false)).toBeNull();
    expect(hireDraftError("41", 40, false)).toBe("You have 40 agency workers.");
    expect(hireDraftError("0", 40, false)).toBe("Hire at least 1 worker.");
    expect(hireDraftError("2.5", 40, false)).toBe("Enter a whole number of workers.");
    expect(hireDraftError("", 40, false)).toBe("Enter a whole number of workers.");
    expect(hireDraftError("1", 0, false)).toBe("There are no agency workers to hire.");
    expect(hireDraftError("1", 40, true)).toMatch(/already being paid/);
    expect(hireDraftError("2", 1, false)).toBe("You have 1 agency worker.");
  });

  it("retire: 1..idle, refused at 0 idle", () => {
    expect(retireDraftError("1", 0)).toMatch(/No staff are idle/);
    expect(retireDraftError("1", 3)).toBeNull();
    expect(retireDraftError("3", 3)).toBeNull();
    expect(retireDraftError("4", 3)).toBe("You have 3 idle workers.");
    expect(retireDraftError("0", 3)).toBe("Retire at least 1 worker.");
    expect(retireDraftError("x", 3)).toBe("Enter a whole number of workers.");
  });

  it("costs workers × the hiring cost", () => {
    expect(hiringCostOf(10, wages)).toBe(3_000);
    expect(hiringCostOf(10, null)).toBeNull();
  });
});

describe("hiring status", () => {
  it("settles on every status but PAYMENT_PENDING", () => {
    expect(isHiringSettled("PAYMENT_PENDING")).toBe(false);
    expect(isHiringSettled("HIRED")).toBe(true);
    expect(isHiringSettled("REJECTED")).toBe(true);
    expect(isHiringSettled("TIMED_OUT")).toBe(true);
  });

  it("words each status", () => {
    expect(hiringStatusText(hiring())).toBe("Paying 3,000 cash to hire 10 workers…");
    expect(hiringStatusText(hiring({ status: "HIRED" }))).toBe("10 workers hired: they are now permanent staff.");
    expect(hiringStatusText(hiring({ status: "REJECTED", workers: 1, cost: 300 }))).toBe("The hiring of 1 worker was refused: not enough cash for 300. Nothing changed.");
    expect(hiringStatusText(hiring({ status: "TIMED_OUT" }))).toMatch(/took too long.*refunded/);
    expect(hiringTone("HIRED")).toBe("good");
    expect(hiringTone("PAYMENT_PENDING")).toBe("pending");
    expect(hiringTone("REJECTED")).toBe("bad");
    expect(hiringTone("TIMED_OUT")).toBe("bad");
  });

  it("knows the empty workforce", () => {
    expect(hasNoStaff(emptyStaff())).toBe(true);
    expect(hasNoStaff(staff())).toBe(false);
    expect(hasNoStaff(staff({ jobs: 0, agencyWorkers: 0, permanentWorkers: 3, idleWorkers: 3 }))).toBe(false);
  });
});

describe("staff messages", () => {
  it("has words for every staff.* code and falls back to the detail", () => {
    for (const code of Object.values(STAFF_ERRORS)) expect(errorMessage(new ApiError(409, code, "raw"))).not.toBe("raw");
    expect(errorMessage(new ApiError(500, "x.y", "raw"))).toBe("raw");
  });
});
