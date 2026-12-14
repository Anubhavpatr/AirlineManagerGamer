import { formatAmount } from "../../../shared/lib/format";
import { Gauge, Managers, StaffLevels, StaffWages, Training, TrainingArea, TrainingStatus, TrainingStep } from "../api/staffApi";
import { parseWorkers } from "./workforce";

/** Plain rules of the Training section and the Managers panel (round 12, brief T-b..T-e). The server stays the authority. */

/** The areas' names (ours, brief T-b). */
export const AREA_LABELS: Readonly<Record<TrainingArea, string>> = {
  GROUND: "Ground operations",
  CABIN: "Cabin service",
  COMMERCIAL: "Sales and partners",
  TECHNICAL: "Engineering"
};

/** The training steps as the form offers them. */
export const STEP_LABELS: Readonly<Record<TrainingStep, string>> = {
  ENTRY: "Entry level (from recruits)",
  PROFESSIONAL: "Professional (from entry level)",
  MANAGER: "Manager (from professionals)"
};

/** Most workers one training may name (brief T-c: 1..1000). */
export const MAX_TRAINING_WORKERS = 1000;

/**
 * Who a step trains (T-c): ENTRY takes recruits (any area may be chosen), PROFESSIONAL the entry
 * workers of the area, MANAGER the professionals of the area. Null when the levels are unknown.
 */
export function eligibleWorkers(levels: StaffLevels | null | undefined, area: TrainingArea, step: TrainingStep): number | null {
  if (!levels) return null;
  if (step === "ENTRY") return levels.recruits;
  if (step === "PROFESSIONAL") return levels.entry[area];
  return levels.professional[area];
}

/** The cost preview: `workers × trainingCost[step]`; null without the training costs. */
export function trainingCostOf(workers: number, step: TrainingStep, wages: Pick<StaffWages, "trainingCost"> | null | undefined): number | null {
  const costs = wages?.trainingCost;
  if (!costs) return null;
  return workers * costs[step];
}

function noneEligible(area: TrainingArea, step: TrainingStep): string {
  if (step === "ENTRY") return "There are no recruits to train. Hire agency workers permanently first.";
  if (step === "PROFESSIONAL") return `There are no entry-level workers in ${AREA_LABELS[area]} to train.`;
  return `There are no professionals in ${AREA_LABELS[area]} to train.`;
}

/** Why a training of `text` workers cannot be sent, or null. */
export function trainDraftError(text: string, eligible: number | null, area: TrainingArea, step: TrainingStep, pending: boolean): string | null {
  if (pending) return "A training is already being paid. Wait until it has settled.";
  if (eligible === null) return "The workforce by level is not known yet.";
  if (eligible < 1) return noneEligible(area, step);
  const n = parseWorkers(text);
  if (n === null) return "Enter a whole number of workers.";
  if (n < 1) return "Train at least 1 worker.";
  const most = Math.min(eligible, MAX_TRAINING_WORKERS);
  if (n > most) return eligible > MAX_TRAINING_WORKERS ? `Train at most ${formatAmount(MAX_TRAINING_WORKERS)} workers at a time.` : `You have ${formatAmount(eligible)} eligible worker${eligible === 1 ? "" : "s"}.`;
  return null;
}

/** Where a gauge stands: full gauges so far and the units in the one filling now (T-d: size 40). */
export interface GaugeProgress {
  full: number;
  filling: number;
  size: number;
}

export function gaugeProgress(gauge: Pick<Gauge, "units" | "size">): GaugeProgress {
  const size = Math.max(1, gauge.size);
  return { full: Math.floor(gauge.units / size), filling: gauge.units % size, size };
}

/** The gauge in words (its text alternative): "Reliability: 10 of 40 units, no full gauge yet, 0 points". */
export function gaugeText(label: string, gauge: Pick<Gauge, "units" | "size" | "points">): string {
  const { full, filling, size } = gaugeProgress(gauge);
  const fullText = full === 0 ? "no full gauge yet" : `${full} full gauge${full === 1 ? "" : "s"}`;
  return `${label}: ${filling} of ${size} units, ${fullText}, ${gauge.points} point${gauge.points === 1 ? "" : "s"}`;
}

/** Permanent workers per level, summed over the areas. */
export interface LevelTotals {
  recruits: number;
  entry: number;
  professional: number;
  managers: number;
}

const sum = (perArea: Record<TrainingArea, number>) => Object.values(perArea).reduce((a, b) => a + b, 0);

export function levelTotals(levels: StaffLevels): LevelTotals {
  return { recruits: levels.recruits, entry: sum(levels.entry), professional: sum(levels.professional), managers: levels.managers };
}

/** "9 of 12 workers covered" (T-e: `covered` of `permanent − managers`). */
export function coverageText(managers: Pick<Managers, "managers" | "covered">, permanentWorkers: number): string {
  const coverable = Math.max(0, permanentWorkers - managers.managers);
  return `${formatAmount(managers.covered)} of ${formatAmount(coverable)} worker${coverable === 1 ? "" : "s"} covered`;
}

/** The over-ratio warning (T-e), or null within the ratio. `surchargePerDay` is the whole surcharge (decision 4). */
export function managersWarning(managers: Managers, permanentWorkers: number): string | null {
  if (!managers.overRatio) return null;
  const uncovered = Math.max(0, permanentWorkers - managers.managers - managers.covered);
  return (
    `Too few managers: each covers ${formatAmount(managers.coverPerManager)} workers, so ${formatAmount(uncovered)} are not covered, ` +
    `and past that ratio your managers cost ${formatAmount(managers.surchargePerDay)} cash more per day. Train more managers or retire idle staff.`
  );
}

/** The stop condition of a training's poll: the wallet has answered, or the payment timed out. */
export function isTrainingSettled(status: TrainingStatus): boolean {
  return status !== "PAYMENT_PENDING";
}

const workersText = (n: number) => `${formatAmount(n)} worker${n === 1 ? "" : "s"}`;

/** "to entry level in Ground operations", "from Engineering to manager". */
export function stepText(step: TrainingStep, area: TrainingArea): string {
  if (step === "ENTRY") return `to entry level in ${AREA_LABELS[area]}`;
  if (step === "PROFESSIONAL") return `to professional in ${AREA_LABELS[area]}`;
  return `from ${AREA_LABELS[area]} to manager`;
}

/** What the player reads about a training, per status; TRAINED shows the workers actually trained. */
export function trainingStatusText(training: Pick<Training, "status" | "workers" | "cost" | "step" | "area" | "trained">): string {
  const what = stepText(training.step, training.area);
  switch (training.status) {
    case "PAYMENT_PENDING":
      return `Paying ${formatAmount(training.cost)} cash to train ${workersText(training.workers)} ${what}…`;
    case "TRAINED": {
      const trained = training.trained ?? training.workers;
      const capped = trained < training.workers ? ` ${workersText(training.workers - trained)} no longer eligible: their share is refunded.` : "";
      return `${workersText(trained)} trained ${what}.${capped}`;
    }
    case "REJECTED":
      return `The training of ${workersText(training.workers)} was refused: not enough cash for ${formatAmount(training.cost)}. Nothing changed.`;
    case "TIMED_OUT":
      return `The payment for the training of ${workersText(training.workers)} took too long and was cancelled. Nothing changed; any late payment is refunded.`;
  }
}

export function trainingTone(status: TrainingStatus): "pending" | "good" | "bad" {
  if (status === "TRAINED") return "good";
  if (status === "PAYMENT_PENDING") return "pending";
  return "bad";
}
