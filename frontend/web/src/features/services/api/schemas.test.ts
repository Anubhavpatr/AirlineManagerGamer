import { describe, expect, it } from "vitest";
import { CharacteristicsSchema } from "../../operations/api/operationsApi";
import { catalogue, services } from "../testing/fixtures";
import { ServiceCatalogueSchema, ServicesSchema } from "./servicesApi";

describe("ServicesSchema", () => {
  it("parses the default services (all twelve at 0, nothing pending)", () => {
    const parsed = ServicesSchema.parse(services());
    expect(parsed.services).toHaveLength(12);
    expect(parsed.services[0]).toMatchObject({ serviceId: "DESKS", setting: 0, nextSetting: null, effectiveFrom: null, changeableAt: null });
  });

  it("parses a pending change with its cooldown, signed points and a negative cost", () => {
    const body = services(
      { LOUNGES: { nextSetting: 1, effectiveFrom: "2066-12-13", changeableAt: "2066-12-13T00:00:00Z", premiumUnlocked: true } },
      { points: { VALUE_FOR_MONEY: 6, COMFORT: 0, RELIABILITY: -12, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 0 }, costPerPassenger: -1 }
    );
    const parsed = ServicesSchema.parse(body);
    expect(parsed.services[1]).toMatchObject({ nextSetting: 1, effectiveFrom: "2066-12-13", premiumUnlocked: true });
    expect(parsed.costPerPassenger).toBe(-1);
  });

  it("accepts gameDay null (before the world clock starts)", () => {
    expect(ServicesSchema.parse(services({}, { gameDay: null })).gameDay).toBeNull();
  });

  it("accepts an unknown service id and group (a later round)", () => {
    const body = services();
    body.services.push({ ...body.services[0], serviceId: "CARGO_HOLDS", group: "CARGO" });
    expect(ServicesSchema.parse(body).services).toHaveLength(13);
  });

  it("rejects a setting outside −2..2 and a missing unlock flag", () => {
    const bad = services({ DESKS: { setting: 3 } });
    expect(ServicesSchema.safeParse(bad).success).toBe(false);
    const { budgetUnlocked: _b, ...noFlag } = services().services[0];
    expect(ServicesSchema.safeParse({ ...services(), services: [noFlag] }).success).toBe(false);
  });
});

describe("ServiceCatalogueSchema", () => {
  it("parses the catalogue", () => {
    expect(ServiceCatalogueSchema.parse(catalogue())).toHaveLength(12);
  });

  it("rejects an unknown characteristic", () => {
    expect(ServiceCatalogueSchema.safeParse([{ ...catalogue()[0], mainCharacteristic: "SPEED" }]).success).toBe(false);
  });
});

describe("CharacteristicsSchema: the additive services part", () => {
  const base = {
    gameDay: "2066-12-12",
    spendingLevel: 0,
    spendingChangeableAt: null,
    values: { VALUE_FOR_MONEY: 493, COMFORT: 514, RELIABILITY: 500, ONBOARD_EXPERIENCE: 500, EXTRAS: 500, SAFETY: 500 },
    researchPoints: { VALUE_FOR_MONEY: 0, COMFORT: 0, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0 },
    bonuses: { economyShortHaulPercent: 0, premiumPercent: 0, economyBusinessPercent: 0, longHaulPercent: 0, extrasPerPassenger: 0, costPercent: 0 }
  };

  it("parses without it (round 9/10 backend)", () => {
    expect(CharacteristicsSchema.parse(base).services).toBeUndefined();
  });

  it("parses it with signed points, null, or some keys only", () => {
    const services = { VALUE_FOR_MONEY: -7, COMFORT: 14, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 0 };
    expect(CharacteristicsSchema.parse({ ...base, services }).services).toEqual(services);
    expect(CharacteristicsSchema.parse({ ...base, services: null }).services).toBeNull();
    expect(CharacteristicsSchema.parse({ ...base, services: { COMFORT: 14 } }).services).toEqual({ COMFORT: 14 });
  });
});
