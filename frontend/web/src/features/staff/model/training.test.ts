import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { STAFF_ERRORS } from "../api/staffApi";
import { levels, managers, training } from "../testing/fixtures";
import { errorMessage } from "./messages";
import {
  coverageText,
  eligibleWorkers,
  gaugeProgress,
  gaugeText,
  isTrainingSettled,
  levelTotals,
  managersWarning,
  trainDraftError,
  trainingCostOf,
  trainingStatusText,
  trainingTone
} from "./training";

const wages = { trainingCost: { ENTRY: 400, PROFESSIONAL: 900, MANAGER: 2_500 } };
const lv = levels({ recruits: 10, entry: { GROUND: 8, CABIN: 0, COMMERCIAL: 3, TECHNICAL: 0 }, professional: { GROUND: 2, CABIN: 0, COMMERCIAL: 0, TECHNICAL: 1 }, managers: 1 });

describe("eligible workers per step (T-c)", () => {
  it("ENTRY takes recruits in any area; PROFESSIONAL the area's entry workers; MANAGER its professionals", () => {
    expect(eligibleWorkers(lv, "CABIN", "ENTRY")).toBe(10);
    expect(eligibleWorkers(lv, "GROUND", "PROFESSIONAL")).toBe(8);
    expect(eligibleWorkers(lv, "CABIN", "PROFESSIONAL")).toBe(0);
    expect(eligibleWorkers(lv, "TECHNICAL", "MANAGER")).toBe(1);
    expect(eligibleWorkers(null, "GROUND", "ENTRY")).toBeNull();
  });

  it("sums the levels next to the round 10 counts", () => {
    expect(levelTotals(lv)).toEqual({ recruits: 10, entry: 11, professional: 3, managers: 1 });
  });
});

describe("training cost preview: workers × trainingCost[step]", () => {
  it("per step, null without the costs", () => {
    expect(trainingCostOf(10, "ENTRY", wages)).toBe(4_000);
    expect(trainingCostOf(2, "PROFESSIONAL", wages)).toBe(1_800);
    expect(trainingCostOf(1, "MANAGER", wages)).toBe(2_500);
    expect(trainingCostOf(1, "MANAGER", {})).toBeNull();
    expect(trainingCostOf(1, "MANAGER", null)).toBeNull();
  });
});

describe("train draft check: 1..eligible (at most 1000), not while pending", () => {
  it("accepts the bounds and refuses outside them", () => {
    expect(trainDraftError("1", 10, "GROUND", "ENTRY", false)).toBeNull();
    expect(trainDraftError("10", 10, "GROUND", "ENTRY", false)).toBeNull();
    expect(trainDraftError("11", 10, "GROUND", "ENTRY", false)).toBe("You have 10 eligible workers.");
    expect(trainDraftError("2", 1, "GROUND", "MANAGER", false)).toBe("You have 1 eligible worker.");
    expect(trainDraftError("0", 10, "GROUND", "ENTRY", false)).toBe("Train at least 1 worker.");
    expect(trainDraftError("1.5", 10, "GROUND", "ENTRY", false)).toBe("Enter a whole number of workers.");
    expect(trainDraftError("1001", 5_000, "GROUND", "ENTRY", false)).toBe("Train at most 1,000 workers at a time.");
    expect(trainDraftError("1000", 5_000, "GROUND", "ENTRY", false)).toBeNull();
  });

  it("says why nobody can be trained, per step", () => {
    expect(trainDraftError("1", 0, "GROUND", "ENTRY", false)).toMatch(/no recruits/);
    expect(trainDraftError("1", 0, "CABIN", "PROFESSIONAL", false)).toBe("There are no entry-level workers in Cabin service to train.");
    expect(trainDraftError("1", 0, "TECHNICAL", "MANAGER", false)).toBe("There are no professionals in Engineering to train.");
    expect(trainDraftError("1", null, "GROUND", "ENTRY", false)).toMatch(/not known/);
    expect(trainDraftError("1", 10, "GROUND", "ENTRY", true)).toMatch(/already being paid/);
  });
});

describe("gauges (T-d: size 40, 10 points per full gauge)", () => {
  it.each([
    [39, 0, 39],
    [40, 1, 0],
    [79, 1, 39],
    [80, 2, 0]
  ])("%i units: %i full, %i in the gauge filling now", (units, full, filling) => {
    expect(gaugeProgress({ units, size: 40 })).toEqual({ full, filling, size: 40 });
  });

  it("words the gauge for screen readers", () => {
    expect(gaugeText("Reliability", { units: 10, size: 40, points: 0 })).toBe("Reliability: 10 of 40 units, no full gauge yet, 0 points");
    expect(gaugeText("Safety", { units: 45, size: 40, points: 10 })).toBe("Safety: 5 of 40 units, 1 full gauge, 10 points");
    expect(gaugeText("Comfort", { units: 81, size: 40, points: 20 })).toBe("Comfort: 1 of 40 units, 2 full gauges, 20 points");
  });
});

describe("managers (T-e)", () => {
  it("coverage is covered of permanent − managers", () => {
    expect(coverageText(managers({ managers: 1, covered: 9 }), 10)).toBe("9 of 9 workers covered");
    expect(coverageText(managers({ managers: 1, covered: 40 }), 51)).toBe("40 of 50 workers covered");
    expect(coverageText(managers(), 1)).toBe("0 of 1 worker covered");
  });

  it("warns only past the ratio, with the surcharge", () => {
    expect(managersWarning(managers({ managers: 1, covered: 40 }), 41)).toBeNull();
    const warning = managersWarning(managers({ managers: 1, covered: 40, overRatio: true, surchargePerDay: 40 }), 51);
    expect(warning).toContain("10 are not covered");
    expect(warning).toContain("40 cash more per day");
  });
});

describe("training status", () => {
  it("settles on every status but PAYMENT_PENDING", () => {
    expect(isTrainingSettled("PAYMENT_PENDING")).toBe(false);
    for (const s of ["TRAINED", "REJECTED", "TIMED_OUT"] as const) expect(isTrainingSettled(s)).toBe(true);
  });

  it("words each status; TRAINED shows the workers actually trained", () => {
    expect(trainingStatusText(training())).toBe("Paying 4,000 cash to train 10 workers to entry level in Ground operations…");
    expect(trainingStatusText(training({ status: "TRAINED", trained: 10 }))).toBe("10 workers trained to entry level in Ground operations.");
    expect(trainingStatusText(training({ status: "TRAINED", trained: 8 }))).toBe("8 workers trained to entry level in Ground operations. 2 workers no longer eligible: their share is refunded.");
    expect(trainingStatusText(training({ status: "TRAINED", trained: null, step: "MANAGER", workers: 1, area: "TECHNICAL" }))).toBe("1 worker trained from Engineering to manager.");
    expect(trainingStatusText(training({ status: "REJECTED" }))).toBe("The training of 10 workers was refused: not enough cash for 4,000. Nothing changed.");
    expect(trainingStatusText(training({ status: "TIMED_OUT", step: "PROFESSIONAL" }))).toMatch(/took too long.*refunded/);
    expect(trainingTone("TRAINED")).toBe("good");
    expect(trainingTone("PAYMENT_PENDING")).toBe("pending");
    expect(trainingTone("REJECTED")).toBe("bad");
    expect(trainingTone("TIMED_OUT")).toBe("bad");
  });

  it("has words for the six training codes", () => {
    for (const code of [STAFF_ERRORS.invalidArea, STAFF_ERRORS.invalidTrainingStep, STAFF_ERRORS.invalidWorkers, STAFF_ERRORS.notEnoughTrainableWorkers, STAFF_ERRORS.trainingPending, STAFF_ERRORS.trainingNotFound]) {
      expect(errorMessage(new ApiError(409, code, "raw"))).not.toBe("raw");
    }
  });
});
