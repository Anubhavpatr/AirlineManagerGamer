import { describe, expect, it } from "vitest";
import { z } from "zod";
import { emptyStanding, entry, points, rankingPage, standing } from "../testing/fixtures";
import { CharacteristicPointsSchema, RankingPageSchema, StandingSchema } from "./progressionApi";

/** Valid, invalid, null and absent variants per response of the progression api module (round 9). */
const valid: Array<[name: string, schema: z.ZodType, sample: unknown]> = [
  ["Standing", StandingSchema, standing()],
  ["Standing before the first result", StandingSchema, emptyStanding],
  ["Standing at the top (next null)", StandingSchema, standing({ stars: 10, tier: "GLOBAL", next: null })],
  ["Ranking", RankingPageSchema, rankingPage()],
  ["Ranking before the first snapshot", RankingPageSchema, { gameDay: null, players: 0, page: 0, pageSize: 50, entries: [], me: null }],
  ["Ranking with me null", RankingPageSchema, rankingPage({ me: null })],
  ["Points", CharacteristicPointsSchema, points()]
];

const invalid: Array<[name: string, schema: z.ZodType, sample: unknown]> = [
  ["Standing stars above 10", StandingSchema, { ...standing(), stars: 11 }],
  ["Standing unknown tier", StandingSchema, { ...standing(), tier: "WORLD" }],
  ["Standing without next (absent, not null)", StandingSchema, (({ next: _n, ...rest }) => rest)(standing())],
  ["Standing day without recorded", StandingSchema, { ...standing(), days: [{ gameDay: "2066-09-11", structuralProfit: 1 }] }],
  ["Standing fractional average", StandingSchema, { ...standing(), sevenDayAverage: 1.5 }],
  ["Ranking position 0", RankingPageSchema, rankingPage({ entries: [entry(0)] })],
  ["Ranking without me (absent)", RankingPageSchema, (({ me: _m, ...rest }) => rest)(rankingPage())],
  ["Ranking entry without displayName", RankingPageSchema, { ...rankingPage(), entries: [{ position: 1, playerId: "p", sevenDayAverage: 0, stars: 0, tier: "NONE" }] }],
  ["Points negative pool", CharacteristicPointsSchema, points({ unallocated: -10 })],
  ["Points without EXTRAS", CharacteristicPointsSchema, { ...points(), allocated: { VALUE_FOR_MONEY: 0, COMFORT: 0, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0 } }],
  ["Points null allocated", CharacteristicPointsSchema, { ...points(), allocated: null }]
];

describe("progression schemas", () => {
  it.each(valid)("%s parses", (_name, schema, sample) => {
    expect(schema.safeParse(sample).success).toBe(true);
  });

  it.each(invalid)("%s is rejected", (_name, schema, sample) => {
    expect(schema.safeParse(sample).success).toBe(false);
  });

  it("keeps the fields of an entry the screen shows and ignores extra ones", () => {
    const parsed = RankingPageSchema.parse({ ...rankingPage(), entries: [{ ...entry(1), airlineValue: 5 }] });
    expect(parsed.entries[0]).toEqual(entry(1));
  });
});
