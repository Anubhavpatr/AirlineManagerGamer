import { Hiring, Managers, Staff, StaffLevels, Training, TrainingOverview } from "../api/staffApi";

/** Test data for the staff tests only: one hub (25 jobs), a route (7) and an aircraft (8), all agency. */
export function staff(overrides: Partial<Staff> = {}): Staff {
  return {
    jobs: 40,
    agencyWorkers: 40,
    permanentWorkers: 0,
    idleWorkers: 0,
    dailyPayroll: 4_800,
    wages: { agencyPerDay: 120, permanentPerDay: 60, hiringCost: 300 },
    byAsset: { hubs: 25, routes: 7, aircraft: 8 },
    pendingHiring: null,
    ...overrides
  };
}

/** Before the first asset (brief: all zeros, `pendingHiring` null). */
export const emptyStaff = (): Staff => staff({ jobs: 0, agencyWorkers: 0, permanentWorkers: 0, idleWorkers: 0, dailyPayroll: 0, byAsset: { hubs: 0, routes: 0, aircraft: 0 } });

export function hiring(overrides: Partial<Hiring> = {}): Hiring {
  return { requestId: "h-1", workers: 10, cost: 3_000, status: "PAYMENT_PENDING", ...overrides };
}

const zeroAreas = { GROUND: 0, CABIN: 0, COMMERCIAL: 0, TECHNICAL: 0 };

/** Round 12: permanent workers by level (all recruits unless overridden). */
export function levels(overrides: Partial<StaffLevels> = {}): StaffLevels {
  return { recruits: 10, entry: { ...zeroAreas }, professional: { ...zeroAreas }, managers: 0, ...overrides };
}

/** Round 12: the four areas, GROUND with `entry` and `professional`, gauges filled as T-d says. */
export function trainingOverview(entry = 0, professional = 0, overrides: Partial<TrainingOverview> = {}): TrainingOverview {
  const block = (area: "GROUND" | "CABIN" | "COMMERCIAL" | "TECHNICAL", characteristics: TrainingOverview["areas"][number]["characteristics"]) => {
    const e = area === "GROUND" ? entry : 0;
    const p = area === "GROUND" ? professional : 0;
    const units = [e + p, p, Math.floor(p / 2)];
    return {
      area,
      characteristics,
      entry: e,
      professional: p,
      gauges: characteristics.map((characteristic, i) => ({ characteristic, units: units[i]!, size: 40, points: 10 * Math.floor(units[i]! / 40) }))
    };
  };
  return {
    areas: [
      block("GROUND", ["RELIABILITY", "SAFETY", "VALUE_FOR_MONEY"]),
      block("CABIN", ["COMFORT", "ONBOARD_EXPERIENCE", "SAFETY"]),
      block("COMMERCIAL", ["EXTRAS", "VALUE_FOR_MONEY", "COMFORT"]),
      block("TECHNICAL", ["SAFETY", "RELIABILITY", "ONBOARD_EXPERIENCE"])
    ],
    points: { VALUE_FOR_MONEY: 0, COMFORT: 0, RELIABILITY: 10 * Math.floor((entry + professional) / 40), ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 10 * Math.floor(professional / 40) },
    pending: null,
    ...overrides
  };
}

export function managers(overrides: Partial<Managers> = {}): Managers {
  return { managers: 0, coverPerManager: 40, covered: 0, savingPerDay: 0, overRatio: false, surchargePerDay: 0, ...overrides };
}

export function training(overrides: Partial<Training> = {}): Training {
  return { requestId: "t-1", area: "GROUND", step: "ENTRY", workers: 10, cost: 4_000, status: "PAYMENT_PENDING", trained: null, ...overrides };
}

/** Round 12: the first player of the e2e (10 recruits, 30 agency workers), with the round 12 blocks. */
export function trainedStaff(overrides: Partial<Staff> = {}): Staff {
  return staff({
    jobs: 40,
    agencyWorkers: 30,
    permanentWorkers: 10,
    idleWorkers: 0,
    dailyPayroll: 30 * 120 + 10 * 60,
    wages: { agencyPerDay: 120, permanentPerDay: 60, hiringCost: 300, entryPerDay: 70, professionalPerDay: 85, managerPerDay: 160, trainingCost: { ENTRY: 400, PROFESSIONAL: 900, MANAGER: 2_500 } },
    levels: levels(),
    training: trainingOverview(),
    managers: managers(),
    ...overrides
  });
}
