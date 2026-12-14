import { CharacteristicPoints, RankingEntry, RankingPage, Standing } from "../api/progressionApi";

/** Test data for the progression tests only. */
export function standing(overrides: Partial<Standing> = {}): Standing {
  return {
    stars: 2,
    tier: "REGIONAL",
    sevenDayAverage: 21_000,
    gameDay: "2066-09-11",
    days: [
      { gameDay: "2066-09-05", structuralProfit: 15_000, recorded: true },
      { gameDay: "2066-09-06", structuralProfit: 0, recorded: false },
      { gameDay: "2066-09-07", structuralProfit: 30_000, recorded: true },
      { gameDay: "2066-09-08", structuralProfit: -6_000, recorded: true },
      { gameDay: "2066-09-09", structuralProfit: 40_000, recorded: true },
      { gameDay: "2066-09-10", structuralProfit: 28_000, recorded: true },
      { gameDay: "2066-09-11", structuralProfit: 40_000, recorded: true }
    ],
    next: { stars: 3, threshold: 50_000 },
    ...overrides
  };
}

/** Before the first result (brief section A). */
export const emptyStanding: Standing = { stars: 0, tier: "NONE", sevenDayAverage: 0, gameDay: null, days: [], next: { stars: 1, threshold: 5_000 } };

export function entry(position: number, overrides: Partial<RankingEntry> = {}): RankingEntry {
  return { position, playerId: `p-${position}`, displayName: `Airline ${position}`, sevenDayAverage: 100_000 - position * 100, stars: 3, tier: "REGIONAL", ...overrides };
}

export function rankingPage(overrides: Partial<RankingPage> = {}): RankingPage {
  const entries = Array.from({ length: 50 }, (_, i) => entry(i + 1));
  return { gameDay: "2066-09-11", players: 120, page: 0, pageSize: 50, entries, me: entry(3), ...overrides };
}

export function points(overrides: Partial<CharacteristicPoints> = {}): CharacteristicPoints {
  return {
    unallocated: 150,
    allocated: { VALUE_FOR_MONEY: 120, COMFORT: 0, RELIABILITY: 300, ONBOARD_EXPERIENCE: 60, EXTRAS: 0 },
    capPerCharacteristic: 300,
    step: 10,
    ...overrides
  };
}
