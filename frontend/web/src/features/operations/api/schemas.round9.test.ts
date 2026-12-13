import { describe, expect, it } from "vitest";
import { characteristics, dailyResult } from "../testing/fixtures";
import { CharacteristicsSchema, DailyResultSchema } from "./operationsApi";

/** Round 9: the characteristics response and the additive result fields (valid, invalid, null, absent). */
describe("CharacteristicsSchema", () => {
  it("parses the body, with spendingChangeableAt and gameDay null", () => {
    expect(CharacteristicsSchema.safeParse(characteristics()).success).toBe(true);
    expect(CharacteristicsSchema.safeParse(characteristics({ gameDay: null, spendingChangeableAt: "2066-09-13T00:00:00Z" })).success).toBe(true);
    expect(CharacteristicsSchema.safeParse(characteristics({ spendingLevel: -500 })).success).toBe(true);
  });

  it.each([
    ["spending above 500", { ...characteristics(), spendingLevel: 501 }],
    ["fractional spending", { ...characteristics(), spendingLevel: 1.5 }],
    ["value above 1000", { ...characteristics(), values: { ...characteristics().values, COMFORT: 1001 } }],
    ["SAFETY missing", { ...characteristics(), values: (({ SAFETY: _s, ...rest }) => rest)(characteristics().values) }],
    ["bonuses missing", (({ bonuses: _b, ...rest }) => rest)(characteristics())],
    ["spendingChangeableAt absent", (({ spendingChangeableAt: _c, ...rest }) => rest)(characteristics())],
    ["negative research points", { ...characteristics(), researchPoints: { ...characteristics().researchPoints, EXTRAS: -10 } }]
  ])("rejects %s", (_name, sample) => {
    expect(CharacteristicsSchema.safeParse(sample).success).toBe(false);
  });
});

describe("DailyResultSchema loanCharges and structuralProfit (additive)", () => {
  it("parses them present, null and absent", () => {
    expect(DailyResultSchema.parse(dailyResult({ loanCharges: 3_000, structuralProfit: 122_000 }))).toMatchObject({ loanCharges: 3_000, structuralProfit: 122_000 });
    expect(DailyResultSchema.parse(dailyResult({ loanCharges: null, structuralProfit: null })).structuralProfit).toBeNull();
    expect(DailyResultSchema.parse(dailyResult()).loanCharges).toBeUndefined();
  });

  it("rejects a fractional amount", () => {
    expect(DailyResultSchema.safeParse({ ...dailyResult(), structuralProfit: 1.5 }).success).toBe(false);
  });
});
