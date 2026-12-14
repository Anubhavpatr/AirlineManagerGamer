import { afterEach, describe, expect, it, vi } from "vitest";
import { z } from "zod";
import * as http from "../../../shared/api/httpClient";
import { emptyStaff, hiring, staff } from "../testing/fixtures";
import { getHiring, getStaff, hireStaff, HiringSchema, retireStaff, StaffSchema } from "./staffApi";

afterEach(() => vi.restoreAllMocks());

/** One valid and one invalid sample per response schema of the staff api module. */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["Staff (GET /staff, retirement 200)", StaffSchema, staff(), { ...staff(), agencyWorkers: -1 }],
  ["Staff before the first asset", StaffSchema, emptyStaff(), { ...emptyStaff(), jobs: "0" }],
  ["Hiring (202, GET /hiring/{id})", HiringSchema, hiring(), { ...hiring(), status: "PAID" }]
];

describe("staff response schemas", () => {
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
  });
});
