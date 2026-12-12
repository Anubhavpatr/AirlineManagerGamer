import { describe, expect, it } from "vitest";
import { z } from "zod";
import { WalletSchema } from "../../wallet/api/walletApi";
import { conversion, item, lab, overview, walletSample } from "../testing/fixtures";
import {
  LabConversionAcceptedSchema,
  LabConversionSchema,
  LabSchema,
  ResearchItemSchema,
  ResearchOverviewSchema,
  ResearchStartedSchema
} from "./researchApi";

/** One valid and one invalid sample per response schema of the research api module (and the wallet's). */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["ResearchOverview", ResearchOverviewSchema, overview(), { ...overview(), labLevel: -1 }],
  [
    "ResearchOverview (active)",
    ResearchOverviewSchema,
    overview({ active: { researchId: "GEN-BANK-1", status: "IN_PROGRESS", completesAt: "2026-12-13T10:05:00Z" } }),
    { ...overview(), active: { researchId: "GEN-BANK-1", status: "RUNNING", completesAt: null } }
  ],
  ["ResearchItem (GET one)", ResearchItemSchema, item({ startedAt: "2026-12-13T10:00:00Z", completesAt: "2026-12-13T10:05:00Z" }), { ...item(), cost: 1.5 }],
  ["ResearchStarted (202)", ResearchStartedSchema, { researchId: "GEN-BANK-1", requestId: "r-1", status: "PAYMENT_PENDING" }, { researchId: "GEN-BANK-1", status: "STARTED" }],
  ["Lab", LabSchema, lab(), { ...lab(), convertedToday: "no" }],
  ["LabConversionAccepted (202)", LabConversionAcceptedSchema, { conversionId: "c-1", status: "PAYMENT_PENDING", rp: 200_000, expectedCash: 150_000 }, { conversionId: "c-1", status: "", rp: 200_000, expectedCash: 150_000 }],
  ["LabConversion", LabConversionSchema, conversion(), { ...conversion(), rp: -5 }],
  ["Wallet", WalletSchema, walletSample, { ...walletSample, researchPoints: "3M" }]
];

describe("research response schemas", () => {
  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("accepts null and absent optional fields (round 7 contract lesson)", () => {
    const { active: _a, ...noActive } = overview();
    const parsed = ResearchOverviewSchema.parse({ ...noActive, totals: { auditDiscountPercent: 0, simulationDiscountPercent: 0 } });
    expect(parsed.active).toBeNull();
    const { kind: _k, prerequisites: _p, effects: _e, ...bare } = item();
    const one = ResearchItemSchema.parse({ ...bare, prerequisites: null });
    expect(one.prerequisites).toEqual([]);
    expect(one.effects).toEqual([]);
    expect(LabConversionSchema.safeParse({ conversionId: "c-1", status: "PAYMENT_PENDING", rp: 1 }).success).toBe(true);
  });

  it("accepts effects of unknown kinds and without ref or value", () => {
    expect(ResearchItemSchema.safeParse(item({ effects: [{ kind: "STAFF_PERK" }, { kind: "CARGO_UNLOCKED", ref: null }] })).success).toBe(true);
  });
});
