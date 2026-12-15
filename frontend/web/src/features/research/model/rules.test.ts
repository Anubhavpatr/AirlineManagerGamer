import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { RESEARCH_ERRORS } from "../api/researchApi";
import { item, lab } from "../testing/fixtures";
import { bankName, effectsText, effectText } from "./effects";
import { expectedCash, isConversionSettled, labDraftError, rateText } from "./lab";
import { conversionCancelText, errorMessage } from "./messages";
import { indexById, joinNames, missingPrerequisites, prerequisiteText } from "./prerequisites";
import { groupTree, isResearchActive, isResearchSettled, researchStatusView, trackLabel } from "./status";
import { durationText, researchCountdownLabel, researchCountdownText, researchPhase } from "./time";

describe("researchStatusView: the status → label and colour rule", () => {
  it.each([
    ["LOCKED", "Locked", "muted"],
    ["AVAILABLE", "Available", "ready"],
    ["PAYMENT_PENDING", "Awaiting payment", "pending"],
    ["IN_PROGRESS", "In progress", "running"],
    ["DONE", "Done", "done"]
  ] as const)("%s → %s (%s)", (status, label, tone) => {
    expect(researchStatusView(status)).toEqual({ label, tone });
  });

  it("only PAYMENT_PENDING and IN_PROGRESS are active; the rest settle the poll", () => {
    expect(isResearchActive("PAYMENT_PENDING")).toBe(true);
    expect(isResearchActive("IN_PROGRESS")).toBe(true);
    for (const s of ["LOCKED", "AVAILABLE", "DONE"] as const) expect(isResearchSettled(s)).toBe(true);
  });
});

describe("tree grouping", () => {
  it("puts General before Aircraft, unknown tracks after, and levels in order", () => {
    const tree = groupTree([
      item({ researchId: "x", track: "CARGO", level: 1 }),
      item({ researchId: "a2", track: "AIRCRAFT", level: 2 }),
      item({ researchId: "g2", track: "GENERAL", level: 2 }),
      item({ researchId: "g1", track: "GENERAL", level: 1 }),
      item({ researchId: "a1", track: "AIRCRAFT", level: 1 })
    ]);
    expect(tree.map((t) => t.track)).toEqual(["GENERAL", "AIRCRAFT", "CARGO"]);
    expect(tree[0]!.levels.map((l) => l.level)).toEqual([1, 2]);
    expect(trackLabel("GENERAL")).toBe("General research");
    expect(trackLabel("STAFF")).toBe("Staff research");
  });
});

describe("prerequisite text", () => {
  const byId = indexById([
    item({ researchId: "A", name: "Bank I", status: "DONE" }),
    item({ researchId: "B", name: "Laboratory I", status: "AVAILABLE" }),
    item({ researchId: "C", name: "Marketing teams I", status: "LOCKED" })
  ]);

  it("joins names", () => {
    expect(joinNames([])).toBe("");
    expect(joinNames(["A"])).toBe("A");
    expect(joinNames(["A", "B"])).toBe("A and B");
    expect(joinNames(["A", "B", "C"])).toBe("A, B and C");
  });

  it("says none, names only the missing ones, or confirms all are done", () => {
    expect(prerequisiteText([], byId)).toBe("No prerequisites");
    expect(prerequisiteText(["A"], byId)).toBe("Needed Bank I (done)");
    expect(prerequisiteText(["A", "B"], byId)).toBe("Needs Laboratory I first");
    expect(prerequisiteText(["A", "B", "C"], byId)).toBe("Needs Laboratory I and Marketing teams I first");
  });

  it("shows the id of an unknown research and counts it as missing", () => {
    expect(missingPrerequisites(["A", "ZZ"], byId)).toEqual(["ZZ"]);
    expect(prerequisiteText(["ZZ"], byId)).toBe("Needs ZZ first");
  });
});

describe("effect wording", () => {
  it.each([
    [{ kind: "BANK_UNLOCK", ref: "HARBOUR" }, "Unlocks Harbour Bank for loans"],
    [{ kind: "AIRCRAFT_UNLOCK", ref: "MR-170" }, "Unlocks the MR-170 in the aircraft catalogue"],
    [{ kind: "AUDIT_DISCOUNT_PERCENT", value: 20 }, "Audits 20 % cheaper in total"],
    [{ kind: "SIMULATION_DISCOUNT_PERCENT", value: 45 }, "Simulations 45 % cheaper in total"],
    [{ kind: "LAB_LEVEL", value: 2 }, "Laboratory level 2: +100,000 R$ a day and a higher Lab limit"],
    [{ kind: "CARGO_UNLOCKED" }, "Unlocks cargo: freight rates, cargo services and the cargo research"],
    [{ kind: "CARGO_SERVICE_UNLOCK", ref: "COLD_CHAIN:PREMIUM" }, "Unlocks the +2 setting of Cold chain"],
    [{ kind: "CARGO_SERVICE_UNLOCK", ref: "NIGHT_FREIGHTER_SLOTS:BUDGET" }, "Unlocks the −2 setting of Night freighter slots"],
    [{ kind: "CARGO_SERVICE_UNLOCK", ref: "COLD_CHAIN" }, "Unlocks the outer settings of Cold chain"],
    [{ kind: "CARGO_SERVICE_UNLOCK" }, "Unlocks a cargo service setting"],
    [{ kind: "HIRING_DISCOUNT_PERCENT", value: 20 }, "Hiring staff 20 % cheaper in total"],
    [{ kind: "TRAINING_DISCOUNT_PERCENT", value: 25 }, "Training staff 25 % cheaper in total"],
    [{ kind: "MANAGER_COVER_BONUS", value: 10 }, "Each manager covers 10 more workers"],
    [{ kind: "MANAGER_COVER_BONUS", value: null }, "Managers cover more workers"],
    [{ kind: "CHARACTERISTIC_POINTS", value: 100 }, "100 characteristic points"],
    [{ kind: "SOMETHING_NEW", value: 3 }, "Another improvement"],
    [{ kind: "AUDIT_DISCOUNT_PERCENT", value: null }, "Cheaper audits"]
  ])("%o → %s", (effect, text) => {
    expect(effectText(effect)).toBe(text);
  });

  it("words no effect, and unknown bank ids as they are", () => {
    expect(effectsText([])).toEqual(["No direct effect"]);
    expect(bankName("NEWBANK")).toBe("NEWBANK");
  });
});

describe("durations, countdown and poll phase", () => {
  it.each([
    [0, "0 s"],
    [59, "59 s"],
    [60, "1 min"],
    [300, "5 min"],
    [3600, "1 h"],
    [5400, "1 h 30 min"],
    [10_800, "3 h"]
  ])("%i s → %s", (seconds, text) => {
    expect(durationText(seconds)).toBe(text);
  });

  it("counts down to completesAt, rounding up, then says completing", () => {
    const at = 1_000_000;
    expect(researchCountdownText(at, at - 299_001)).toBe("Completes in 5:00");
    expect(researchCountdownText(at, at - 1)).toBe("Completes in 0:01");
    expect(researchCountdownText(at, at)).toBe("Completing now…");
    expect(researchCountdownText(at, at - 3_725_000)).toBe("Completes in 1:02:05");
    expect(researchCountdownLabel(at, at - 61_000)).toBe("Completes in 1 minute 1 second");
  });

  it("chooses payment, countdown or completion polling", () => {
    const now = Date.parse("2026-12-13T10:00:00Z");
    expect(researchPhase(null, now)).toBe("none");
    expect(researchPhase({ status: "PAYMENT_PENDING", completesAt: null }, now)).toBe("payment");
    expect(researchPhase({ status: "IN_PROGRESS", completesAt: "2026-12-13T10:00:01Z" }, now)).toBe("countdown");
    expect(researchPhase({ status: "IN_PROGRESS", completesAt: "2026-12-13T10:00:00Z" }, now)).toBe("completion");
    expect(researchPhase({ status: "IN_PROGRESS", completesAt: null }, now)).toBe("completion");
    expect(researchPhase({ status: "DONE", completesAt: null }, now)).toBe("none");
  });
});

describe("the Lab rules", () => {
  it("expected cash is floor(rp × ratePerMille / 1000)", () => {
    expect(expectedCash(100_000, 750)).toBe(75_000);
    expect(expectedCash(100_001, 750)).toBe(75_000); // 75,000.75 floors
    expect(expectedCash(333_333, 501)).toBe(166_999);
    expect(expectedCash(1_000_000, 1000)).toBe(1_000_000);
    expect(rateText(750)).toBe("0.75 cash per R$");
    expect(rateText(1000)).toBe("1 cash per R$");
  });

  it("checks the amount against the range, the day's limit and the balance (boundaries included)", () => {
    const terms = lab();
    expect(labDraftError("", terms, null)).toBe("Enter an amount of R$.");
    expect(labDraftError("1.5", terms, null)).toBe("Enter a whole amount of R$.");
    expect(labDraftError("99999", terms, null)).toBe("Convert at least 100,000 R$.");
    expect(labDraftError("100000", terms, null)).toBeNull();
    expect(labDraftError("1000000", terms, null)).toBeNull();
    expect(labDraftError("1000001", terms, null)).toBe("Convert at most 1,000,000 R$ today.");
    expect(labDraftError("200000", terms, 199_999)).toBe("You have 199,999 R$.");
    expect(labDraftError("200000", terms, 200_000)).toBeNull();
    expect(labDraftError("200000", lab({ convertedToday: true }), null)).toMatch(/already converted/);
  });

  it("settles on COMPLETED and CANCELLED only", () => {
    expect(isConversionSettled("COMPLETED")).toBe(true);
    expect(isConversionSettled("CANCELLED")).toBe(true);
    expect(isConversionSettled("PAYMENT_PENDING")).toBe(false);
    expect(isConversionSettled("CREDIT_PENDING")).toBe(false);
  });
});

describe("research messages", () => {
  it("has words for every research.* code and falls back to the detail", () => {
    for (const code of Object.values(RESEARCH_ERRORS)) expect(errorMessage(new ApiError(409, code, "raw"))).not.toBe("raw");
    expect(errorMessage(new ApiError(409, RESEARCH_ERRORS.busy, "raw"))).toMatch(/Another research is already running/);
    expect(errorMessage(new ApiError(409, RESEARCH_ERRORS.locked, "raw"))).toMatch(/locked/);
    expect(errorMessage(new ApiError(409, RESEARCH_ERRORS.alreadyDone, "raw"))).toMatch(/already finished/);
    expect(errorMessage(new ApiError(500, "x.y", "raw"))).toBe("raw");
    expect(conversionCancelText("wallet.insufficient_funds")).toMatch(/Not enough research dollars/);
    expect(conversionCancelText(null)).toMatch(/cancelled/);
  });
});
