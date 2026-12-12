import { z } from "zod";
import { httpGet, httpPost } from "../../../shared/api/httpClient";

/**
 * Mirrors research-service's HTTP API (docs/next/round-8-research-loans-brief.md, section A "HTTP
 * API"; frozen for round 8). Versioned with the backend: change both together. The player is taken
 * from the JWT only; foreign ids are 404. Every response is parsed with the schema next to it; the
 * types are inferred from the schemas. Fields the brief does not freeze field by field are
 * `.nullable().optional()` (round 7 contract lesson), so the app also runs against a backend that
 * leaves them out.
 */

const whole = z.number().int();
const amount = whole.min(0);

/** LOCKED (prerequisites missing) → AVAILABLE → PAYMENT_PENDING → IN_PROGRESS → DONE; a rejected debit goes back to AVAILABLE. */
export const ResearchStatusSchema = z.enum(["LOCKED", "AVAILABLE", "PAYMENT_PENDING", "IN_PROGRESS", "DONE"]);
export type ResearchStatus = z.infer<typeof ResearchStatusSchema>;

/**
 * One effect of a research, the shape of `ResearchCompleted.effects` (`{ kind, ref, value }`).
 * `kind` is a string, not an enum: consumers ignore unknown kinds (section A "Events"), and the
 * screen words them generically (decision 3).
 */
export const ResearchEffectSchema = z.object({
  kind: z.string(),
  ref: z.string().nullable().optional(),
  value: z.number().nullable().optional()
});
export type ResearchEffect = z.infer<typeof ResearchEffectSchema>;

/** One research of the tree, with the player's state of it. */
export const ResearchItemSchema = z.object({
  researchId: z.string(),
  /** "GENERAL" | "AIRCRAFT" this round; a string so a later track (cargo, services) still parses. */
  track: z.string(),
  level: whole.min(0),
  /** BANK, LAB, TEAM, OFFICE, CARGO, BONUS, AIRCRAFT …: display only. */
  kind: z.string().nullable().optional(),
  name: z.string(),
  /** Price in research dollars (R$); 0 for a bonus research. */
  cost: amount,
  durationSeconds: amount,
  /** Ids of the researches that must be DONE first. */
  prerequisites: z.array(z.string()).nullable().optional().transform((p) => p ?? []),
  status: ResearchStatusSchema,
  effects: z.array(ResearchEffectSchema).nullable().optional().transform((e) => e ?? []),
  /** Only on `GET /research/{id}`: ISO instants, null until started. */
  startedAt: z.string().nullable().optional(),
  completesAt: z.string().nullable().optional()
});
export type ResearchItem = z.infer<typeof ResearchItemSchema>;

/** The one research PAYMENT_PENDING or IN_PROGRESS (at most one per player). */
export const ActiveResearchSchema = z.object({
  researchId: z.string(),
  status: ResearchStatusSchema,
  /** ISO instant; null while the payment is pending. */
  completesAt: z.string().nullable().optional()
});
export type ActiveResearch = z.infer<typeof ActiveResearchSchema>;

export const ResearchTotalsSchema = z.object({
  auditDiscountPercent: z.number().min(0).max(100),
  simulationDiscountPercent: z.number().min(0).max(100),
  cargoUnlocked: z.boolean().nullable().optional()
});
export type ResearchTotals = z.infer<typeof ResearchTotalsSchema>;

/** `GET /api/research`: the player's profile and the whole tree. */
export const ResearchOverviewSchema = z.object({
  labLevel: whole.min(0),
  /** R$ credited every game day: 200,000 + 100,000 × labLevel. */
  dailyBudget: amount,
  active: ActiveResearchSchema.nullable().optional().transform((a) => a ?? null),
  totals: ResearchTotalsSchema,
  items: z.array(ResearchItemSchema)
});
export type ResearchOverview = z.infer<typeof ResearchOverviewSchema>;

/** The 202 of a start: the cost is requested from the wallet. */
export const ResearchStartedSchema = z.object({
  researchId: z.string(),
  requestId: z.string().nullable().optional(),
  status: ResearchStatusSchema
});
export type ResearchStarted = z.infer<typeof ResearchStartedSchema>;

/** `GET /api/research/lab`: today's conversion terms. */
export const LabSchema = z.object({
  /** Cash per 1,000 R$ today (500..1000). */
  ratePerMille: whole.positive(),
  minRp: amount,
  maxRp: amount,
  /** One conversion per game day. */
  convertedToday: z.boolean()
});
export type Lab = z.infer<typeof LabSchema>;

/**
 * A conversion's status. Only COMPLETED and CANCELLED are named by the brief (the stop condition);
 * the saga's intermediate names are not frozen, so the status is a string (decision 4).
 */
export const ConversionStatusSchema = z.string().min(1);

/** The 202 of a conversion: the R$ debit is requested, then the cash credit. */
export const LabConversionAcceptedSchema = z.object({
  conversionId: z.string(),
  status: ConversionStatusSchema,
  rp: amount,
  expectedCash: amount
});
export type LabConversionAccepted = z.infer<typeof LabConversionAcceptedSchema>;

/** `GET /api/research/lab/conversions/{id}`. */
export const LabConversionSchema = z.object({
  conversionId: z.string(),
  status: ConversionStatusSchema,
  rp: amount,
  /** Cash credited; null (or absent) until COMPLETED. */
  cash: amount.nullable().optional(),
  cancelReason: z.string().nullable().optional()
});
export type LabConversion = z.infer<typeof LabConversionSchema>;

/** Stable error codes of research-service the client has words for. */
export const RESEARCH_ERRORS = {
  notFound: "research.not_found",
  locked: "research.locked",
  alreadyDone: "research.already_done",
  busy: "research.busy",
  labAmountOutOfRange: "research.lab_amount_out_of_range",
  labLimit: "research.lab_limit"
} as const;
export type ResearchErrorCode = (typeof RESEARCH_ERRORS)[keyof typeof RESEARCH_ERRORS];

const researchPath = (id: string) => `/research/${encodeURIComponent(id)}`;

export function getResearchOverview(): Promise<ResearchOverview> {
  return httpGet("/research", ResearchOverviewSchema);
}

export function getResearch(researchId: string): Promise<ResearchItem> {
  return httpGet(researchPath(researchId), ResearchItemSchema);
}

export function startResearch(researchId: string): Promise<ResearchStarted> {
  return httpPost(`${researchPath(researchId)}/start`, undefined, ResearchStartedSchema);
}

export function getLab(): Promise<Lab> {
  return httpGet("/research/lab", LabSchema);
}

export function convertResearchPoints(rp: number): Promise<LabConversionAccepted> {
  return httpPost("/research/lab/conversions", { rp }, LabConversionAcceptedSchema);
}

export function getLabConversion(conversionId: string): Promise<LabConversion> {
  return httpGet(`/research/lab/conversions/${encodeURIComponent(conversionId)}`, LabConversionSchema);
}
