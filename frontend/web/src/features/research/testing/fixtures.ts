import { Lab, LabConversion, ResearchItem, ResearchOverview } from "../api/researchApi";

/** Test data for the research tests only. */
export function item(overrides: Partial<ResearchItem> = {}): ResearchItem {
  return {
    researchId: "GEN-BANK-1",
    track: "GENERAL",
    level: 1,
    kind: "BANK",
    name: "Bank I",
    cost: 600_000,
    durationSeconds: 300,
    prerequisites: [],
    status: "AVAILABLE",
    effects: [{ kind: "BANK_UNLOCK", ref: "HARBOUR", value: null }],
    ...overrides
  };
}

export function overview(overrides: Partial<ResearchOverview> = {}): ResearchOverview {
  return {
    labLevel: 0,
    dailyBudget: 200_000,
    active: null,
    totals: { auditDiscountPercent: 10, simulationDiscountPercent: 0, cargoUnlocked: false },
    items: [
      item(),
      item({ researchId: "GEN-LAB-1", kind: "LAB", name: "Laboratory I", cost: 500_000, effects: [{ kind: "LAB_LEVEL", ref: null, value: 1 }] }),
      item({ researchId: "GEN-TEAM-1", kind: "TEAM", name: "Marketing teams I", cost: 300_000, status: "DONE", effects: [{ kind: "AUDIT_DISCOUNT_PERCENT", ref: null, value: 10 }] }),
      item({
        researchId: "GEN-BANK-2",
        level: 2,
        name: "Bank II",
        cost: 1_500_000,
        durationSeconds: 1200,
        prerequisites: ["GEN-BANK-1"],
        status: "LOCKED",
        effects: [{ kind: "BANK_UNLOCK", ref: "NORTHLINE", value: null }]
      }),
      item({
        researchId: "AIR-AL-140",
        track: "AIRCRAFT",
        level: 1,
        kind: "AIRCRAFT",
        name: "Aerolis AL-140",
        cost: 2_000_000,
        durationSeconds: 900,
        status: "AVAILABLE",
        effects: [{ kind: "AIRCRAFT_UNLOCK", ref: "AL-140", value: null }]
      })
    ],
    ...overrides
  };
}

export function lab(overrides: Partial<Lab> = {}): Lab {
  return { ratePerMille: 750, minRp: 100_000, maxRp: 1_000_000, convertedToday: false, ...overrides };
}

export function conversion(overrides: Partial<LabConversion> = {}): LabConversion {
  return { conversionId: "c-1", status: "COMPLETED", rp: 200_000, cash: 150_000, ...overrides };
}

export const walletSample = { playerId: "p-1", cash: 5_000_000, credits: 1, prestige: 0, researchPoints: 3_000_000 };
