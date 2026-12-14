import { z } from "zod";
import { httpGet, httpPut } from "../../../shared/api/httpClient";
import { CHARACTERISTICS } from "../../operations/api/operationsApi";

/**
 * Mirrors operations-service's services API (docs/next/round-11-brief.md, Part 1 S-d; frozen for
 * round 11). Versioned with the backend: change both together. The player is taken from the JWT
 * only. Every response is parsed with the schema next to it; the types are inferred. `serviceId` and
 * `group` are plain strings (decision 2 of docs/decisions/agent-servicesui.md): the page labels the
 * twelve it knows and shows the raw id of any other.
 */

/** A setting: −2 (budget, locked until researched) … 0 (neutral) … +2 (premium, locked until researched). */
export const ServiceSettingSchema = z.number().int().min(-2).max(2);
export type ServiceSetting = z.infer<typeof ServiceSettingSchema>;

const CharacteristicSchema = z.enum(CHARACTERISTICS);
const signed = z.number().int();

/** One service of the player: today's setting, the pending one, the cooldown and the unlocks. */
export const ServiceStateSchema = z.object({
  serviceId: z.string(),
  group: z.string(),
  /** Today's setting. */
  setting: ServiceSettingSchema,
  /** The setting from `effectiveFrom`; null when no change is pending. */
  nextSetting: ServiceSettingSchema.nullable(),
  /** ISO game date (or instant) the pending setting applies from; null when none is pending. */
  effectiveFrom: z.string().nullable(),
  /** ISO game instant from which the service may change again; null when it may change now. */
  changeableAt: z.string().nullable(),
  /** −2 unlocked by research. */
  budgetUnlocked: z.boolean(),
  /** +2 unlocked by research. */
  premiumUnlocked: z.boolean()
});
export type ServiceState = z.infer<typeof ServiceStateSchema>;

/** Characteristic points from today's settings (signed: the counterweight loses points). */
export const ServicePointsSchema = z.object({
  VALUE_FOR_MONEY: signed,
  COMFORT: signed,
  RELIABILITY: signed,
  ONBOARD_EXPERIENCE: signed,
  EXTRAS: signed,
  SAFETY: signed
});
export type ServicePoints = z.infer<typeof ServicePointsSchema>;

/** `GET /api/operations/services` and the 200 of the PUT. `gameDay` null before the world clock starts. */
export const ServicesSchema = z.object({
  gameDay: z.string().nullable(),
  /** All twelve, in catalogue order. */
  services: z.array(ServiceStateSchema),
  points: ServicePointsSchema,
  /** Whole CASH per passenger from today's settings; negative is a saving. */
  costPerPassenger: signed
});
export type Services = z.infer<typeof ServicesSchema>;

/** One entry of the static catalogue: per step `s`, `M += s × mainPerStep`, `W −= s × counterPerStep`, cost `s × costPerStep`. */
export const ServiceCatalogueEntrySchema = z.object({
  serviceId: z.string(),
  group: z.string(),
  mainCharacteristic: CharacteristicSchema,
  mainPerStep: z.number().int().min(0),
  counterCharacteristic: CharacteristicSchema,
  counterPerStep: z.number().int().min(0),
  costPerStep: z.number().int().min(0)
});
export type ServiceCatalogueEntry = z.infer<typeof ServiceCatalogueEntrySchema>;

export const ServiceCatalogueSchema = z.array(ServiceCatalogueEntrySchema);

/** Stable error codes of the services endpoints the client has words for. */
export const SERVICES_ERRORS = {
  unknownService: "operations.unknown_service",
  invalidSetting: "operations.invalid_setting",
  settingLocked: "operations.setting_locked",
  changeCooldown: "operations.service_change_cooldown"
} as const;
export type ServicesErrorCode = (typeof SERVICES_ERRORS)[keyof typeof SERVICES_ERRORS];

export function getServices(): Promise<Services> {
  return httpGet("/operations/services", ServicesSchema);
}

export function getServiceCatalogue(): Promise<ServiceCatalogueEntry[]> {
  return httpGet("/operations/services/catalogue", ServiceCatalogueSchema);
}

/** `200` with the services; the setting applies from the next game day. */
export function changeService(serviceId: string, setting: number): Promise<Services> {
  return httpPut(`/operations/services/${encodeURIComponent(serviceId)}`, { setting }, ServicesSchema);
}
