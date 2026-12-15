import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { CARGO_ERRORS } from "../api/cargoApi";
import { cargoServices } from "../testing/fixtures";
import { cooldownFrom, errorMessage } from "./messages";
import {
  bpText,
  cargoPreview,
  CargoPreviewInput,
  cargoServiceLabel,
  cargoServicesByGroup,
  cargoSettingText,
  characteristicEffectText,
  demandBand,
  penaltyText,
  previewLimitText,
  rateError,
  serviceCostPerTonne
} from "./rules";

const service = (id: string) => cargoServices().services.find((s) => s.serviceId === id)!;

describe("demandBand (C-b)", () => {
  it.each([
    [0, 3],
    [999, 3],
    [1_000, 5],
    [3_999, 5],
    [4_000, 7]
  ])("%i km → %i tonnes per point", (km, tonnes) => {
    expect(demandBand(km).tonnesPerPoint).toBe(tonnes);
  });
});

describe("rateError: the range around the reference rate", () => {
  // Reference 609: ceil(304.5) = 305 to 1,218.
  it.each([
    ["304", "Between 305 and 1,218."],
    ["305", null],
    ["609", null],
    ["1218", null],
    ["1219", "Between 305 and 1,218."],
    ["", "Enter a rate."],
    ["609.5", "Enter a whole amount."],
    ["abc", "Enter a whole amount."]
  ])("%s → %s", (text, error) => {
    expect(rateError(text, 609)).toBe(error);
  });
});

describe("cargoPreview: the server's formulas (C-b)", () => {
  const at = (overrides: Partial<CargoPreviewInput> = {}) =>
    cargoPreview({ demandPerDay: 100, referenceRate: 200, rate: 200, capacityPerDay: 1_000, characteristics: { TRANSIT: 500, COVERAGE: 500 }, ...overrides });

  it("at the reference rate: the plain demand, both legs, rate × tonnes", () => {
    expect(at()).toEqual({ demandAtRate: 100, demandCaptured: 100, tonnes: 200, revenue: 40_000 });
  });

  it("at half the reference the factor is capped at 1.5, at twice it is 0", () => {
    expect(at({ rate: 100 })).toEqual({ demandAtRate: 150, demandCaptured: 150, tonnes: 300, revenue: 30_000 });
    expect(at({ rate: 400 })).toEqual({ demandAtRate: 0, demandCaptured: 0, tonnes: 0, revenue: 0 });
  });

  it("floors the rate ratio before the factor", () => {
    // 10,000 × 220 / 609 = 3,612.4… → 3,612; factor 15,000 (capped). 10,000 × 800 / 609 = 13,136.2 → 6,864 bp.
    expect(at({ referenceRate: 609, rate: 800, demandPerDay: 140 }).demandAtRate).toBe(Math.floor((140 * 6_864) / 10_000));
  });

  it("COVERAGE moves the demand by ±10 %", () => {
    expect(at({ characteristics: { TRANSIT: 500, COVERAGE: 0 } }).demandCaptured).toBe(90);
    expect(at({ characteristics: { TRANSIT: 500, COVERAGE: 1_000 } }).demandCaptured).toBe(110);
  });

  it("TRANSIT moves the revenue by ±10 %, not the tonnes", () => {
    expect(at({ characteristics: { TRANSIT: 0, COVERAGE: 500 } })).toMatchObject({ tonnes: 200, revenue: 36_000 });
    expect(at({ characteristics: { TRANSIT: 1_000, COVERAGE: 500 } })).toMatchObject({ tonnes: 200, revenue: 44_000 });
  });

  it("the capacity caps each leg", () => {
    expect(at({ capacityPerDay: 60 })).toMatchObject({ demandCaptured: 100, tonnes: 120, revenue: 24_000 });
    expect(at({ capacityPerDay: 0 })).toMatchObject({ tonnes: 0, revenue: 0 });
  });

  it("says what limits the route", () => {
    expect(previewLimitText(at({ capacityPerDay: 0 }), 0)).toMatch(/No freighter flies this route today/);
    expect(previewLimitText(at({ rate: 400 }), 60)).toBe("No shipper pays this rate.");
    expect(previewLimitText(at({ capacityPerDay: 60 }), 60)).toMatch(/freighters are full/);
    expect(previewLimitText(at({ capacityPerDay: 100 }), 100)).toMatch(/have room/);
  });
});

describe("services, characteristics and the penalty in words", () => {
  it("words a setting: points, cash per tonne, and lost passengers only on a positive specialised step", () => {
    expect(cargoSettingText(service("PRIORITY_RAMP"), 0)).toBe("No change");
    expect(cargoSettingText(service("PRIORITY_RAMP"), 1)).toBe("Transit +30, +1 cash per tonne");
    expect(cargoSettingText(service("COLD_CHAIN"), -2)).toBe("Coverage −50, −2 cash per tonne");
    expect(cargoSettingText(service("BONDED_WAREHOUSE"), 2)).toBe("Coverage +80, +2 cash per tonne, passenger demand −2 %");
    expect(cargoSettingText(service("NIGHT_FREIGHTER_SLOTS"), -1)).toBe("Transit −40, −1 cash per tonne");
  });

  it("the cost per tonne is the sum of today's settings, never below 0", () => {
    expect(serviceCostPerTonne([{ setting: 2 }, { setting: -1 }, { setting: 1 }])).toBe(2);
    expect(serviceCostPerTonne([{ setting: -2 }, { setting: 1 }])).toBe(0);
    expect(serviceCostPerTonne([])).toBe(0);
  });

  it("words the characteristics' effect and the penalty", () => {
    expect([0, 500, 530, 1_000].map(characteristicEffectText)).toEqual(["−10 %", "0 %", "+0.6 %", "+10 %"]);
    expect(bpText(150)).toBe("1.5 %");
    expect(penaltyText(0)).toBeNull();
    expect(penaltyText(100)).toBe("Your specialised cargo services lower the passenger demand of all your routes by 1 %.");
  });

  it("groups in catalogue order and labels, unknown ids as they are", () => {
    expect(cargoServicesByGroup(cargoServices().services).map((g) => [g.group, g.services.length])).toEqual([
      ["HANDLING", 3],
      ["COMMERCIAL", 3]
    ]);
    for (const s of cargoServices().services) expect(cargoServiceLabel(s.serviceId)).not.toBe(s.serviceId);
    expect(cargoServiceLabel("DRONES")).toBe("DRONES");
  });
});

describe("cargo messages", () => {
  it.each(Object.values(CARGO_ERRORS))("has words for %s", (code) => {
    expect(errorMessage(new ApiError(409, code, "raw"))).not.toBe("raw");
  });

  it("falls back to the detail, and reads changeableAt of the two cooldowns only", () => {
    expect(errorMessage(new ApiError(500, "x.y", "raw"))).toBe("raw");
    const at = { changeableAt: "2066-12-13T00:00:00Z" };
    expect(cooldownFrom(new ApiError(409, CARGO_ERRORS.rateChangeCooldown, "x", at))).toBe(at.changeableAt);
    expect(cooldownFrom(new ApiError(409, CARGO_ERRORS.serviceChangeCooldown, "x", at))).toBe(at.changeableAt);
    expect(cooldownFrom(new ApiError(409, CARGO_ERRORS.serviceChangeCooldown, "x"))).toBeNull();
    expect(cooldownFrom(new ApiError(409, CARGO_ERRORS.settingLocked, "x", at))).toBeNull();
  });
});
