import { afterEach, describe, expect, it, vi } from "vitest";
import { z } from "zod";
import * as http from "../../../shared/api/httpClient";
import { emptyStaff, hiring, managers, staff, trainedStaff, training, trainingOverview } from "../testing/fixtures";
import { getHiring, getStaff, getTraining, hireStaff, HiringSchema, retireStaff, StaffSchema, TrainingSchema, trainStaff } from "./staffApi";

afterEach(() => vi.restoreAllMocks());

/** One valid and one invalid sample per response schema of the staff api module. */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["Staff (GET /staff, retirement 200)", StaffSchema, staff(), { ...staff(), agencyWorkers: -1 }],
  ["Staff before the first asset", StaffSchema, emptyStaff(), { ...emptyStaff(), jobs: "0" }],
  ["Hiring (202, GET /hiring/{id})", HiringSchema, hiring(), { ...hiring(), status: "PAID" }],
  ["Staff with levels, training and managers (round 12)", StaffSchema, trainedStaff(), { ...trainedStaff(), managers: { ...managers(), overRatio: "no" } }],
  ["Staff: a gauge of an unknown characteristic", StaffSchema, trainedStaff({ training: trainingOverview(10, 2) }), {
    ...trainedStaff(),
    training: { ...trainingOverview(), areas: [{ ...trainingOverview().areas[0]!, gauges: [{ characteristic: "SPEED", units: 1, size: 40, points: 0 }] }] }
  }],
  ["Training (202, GET /training/{id})", TrainingSchema, training(), { ...training(), status: "HIRED" }],
  ["Training: an unknown area", TrainingSchema, training({ area: "TECHNICAL" }), { ...training(), area: "OFFICE" }]
];

describe("staff response schemas", () => {
  it("round 12: levels, training and managers are optional (an older backend), training.pending null or set", () => {
    const { levels: _l, training: _t, managers: _m, ...round10 } = trainedStaff();
    expect(StaffSchema.parse(round10).training).toBeUndefined();
    expect(StaffSchema.parse(trainedStaff()).training?.pending).toBeNull();
    expect(StaffSchema.parse(trainedStaff({ training: trainingOverview(0, 0, { pending: training() }) })).training?.pending?.requestId).toBe("t-1");
    const { trainingCost: _c, entryPerDay: _e, professionalPerDay: _p, managerPerDay: _mg, ...oldWages } = trainedStaff().wages!;
    expect(StaffSchema.parse(trainedStaff({ wages: oldWages })).wages?.trainingCost).toBeUndefined();
  });

  it("round 12: every training status; trained null, a count, or absent", () => {
    for (const status of ["PAYMENT_PENDING", "TRAINED", "REJECTED", "TIMED_OUT"] as const) expect(TrainingSchema.parse(training({ status })).status).toBe(status);
    expect(TrainingSchema.parse(training({ status: "TRAINED", trained: 8 })).trained).toBe(8);
    const { trained: _t, ...noTrained } = training();
    expect(TrainingSchema.safeParse(noTrained).success).toBe(true);
    expect(TrainingSchema.safeParse({ ...training(), trained: -1 }).success).toBe(false);
  });

  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("parses every hiring status", () => {
    for (const status of ["PAYMENT_PENDING", "HIRED", "REJECTED", "TIMED_OUT"] as const) expect(HiringSchema.parse(hiring({ status })).status).toBe(status);
  });

  it("pendingHiring: present, null and absent", () => {
    expect(StaffSchema.parse(staff({ pendingHiring: { requestId: "h-1", workers: 10, cost: 3_000 } })).pendingHiring).toEqual({ requestId: "h-1", workers: 10, cost: 3_000 });
    expect(StaffSchema.parse(staff({ pendingHiring: null })).pendingHiring).toBeNull();
    const { pendingHiring: _p, ...bare } = staff();
    expect(StaffSchema.parse(bare).pendingHiring).toBeUndefined();
  });

  it("wages and byAsset may be absent, but not partial", () => {
    const { wages: _w, byAsset: _b, ...bare } = staff();
    expect(StaffSchema.safeParse(bare).success).toBe(true);
    expect(StaffSchema.safeParse({ ...staff(), wages: { agencyPerDay: 120, permanentPerDay: 60 } }).success).toBe(false);
    expect(StaffSchema.safeParse({ ...staff(), byAsset: { hubs: 25, routes: 7 } }).success).toBe(false);
    expect(StaffSchema.safeParse({ ...staff(), wages: null }).success).toBe(false);
  });

  it.each([
    ["a fractional payroll", { ...staff(), dailyPayroll: 1.5 }],
    ["jobs missing", (({ jobs: _j, ...rest }) => rest)(staff())],
    ["a pending hiring without requestId", { ...staff(), pendingHiring: { workers: 1, cost: 300 } }],
    ["a negative hiring cost", { ...staff(), wages: { agencyPerDay: 120, permanentPerDay: 60, hiringCost: -300 } }]
  ])("rejects %s", (_name, sample) => {
    expect(StaffSchema.safeParse(sample).success).toBe(false);
  });
});

describe("staff api functions", () => {
  it("call the frozen paths with the bodies of the brief", async () => {
    const get = vi.spyOn(http, "httpGet").mockResolvedValue(staff());
    const post = vi.spyOn(http, "httpPost").mockResolvedValue(hiring());
    await getStaff();
    expect(get).toHaveBeenLastCalledWith("/staff", StaffSchema);
    await getHiring("h 1");
    expect(get).toHaveBeenLastCalledWith("/staff/hiring/h%201", HiringSchema);
    await hireStaff(10);
    expect(post).toHaveBeenLastCalledWith("/staff/hiring", { workers: 10 }, HiringSchema);
    await retireStaff(2);
    expect(post).toHaveBeenLastCalledWith("/staff/retirement", { workers: 2 }, StaffSchema);
    await trainStaff({ area: "CABIN", step: "PROFESSIONAL", workers: 3 });
    expect(post).toHaveBeenLastCalledWith("/staff/training", { area: "CABIN", step: "PROFESSIONAL", workers: 3 }, TrainingSchema);
    await getTraining("t 1");
    expect(get).toHaveBeenLastCalledWith("/staff/training/t%201", TrainingSchema);
  });
});
