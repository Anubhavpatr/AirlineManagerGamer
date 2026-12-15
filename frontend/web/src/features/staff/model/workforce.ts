import { formatAmount } from "../../../shared/lib/format";
import { Hiring, HiringStatus, Staff, StaffPerks, StaffWages } from "../api/staffApi";

/** True before the first asset: every count is 0 (brief: "all zeros"). */
export function hasNoStaff(staff: Pick<Staff, "jobs" | "agencyWorkers" | "permanentWorkers" | "idleWorkers">): boolean {
  return staff.jobs === 0 && staff.agencyWorkers === 0 && staff.permanentWorkers === 0 && staff.idleWorkers === 0;
}

/**
 * What the payroll would save each game day if every agency worker were hired permanently:
 * `agency × (agencyPerDay − permanentPerDay)`, never below 0. Idle permanent staff are paid either
 * way. Null when the wages are unknown.
 */
export function savedPerDayIfAllPermanent(agencyWorkers: number, wages: Pick<StaffWages, "agencyPerDay" | "permanentPerDay"> | null | undefined): number | null {
  if (!wages) return null;
  return Math.max(0, agencyWorkers * (wages.agencyPerDay - wages.permanentPerDay));
}

/** The agency workers' part of the daily payroll, 0..1; 0 for an empty payroll; null without wages. */
export function agencyShareOfPayroll(agencyWorkers: number, dailyPayroll: number, wages: Pick<StaffWages, "agencyPerDay"> | null | undefined): number | null {
  if (!wages) return null;
  if (dailyPayroll <= 0) return 0;
  return Math.min(1, (agencyWorkers * wages.agencyPerDay) / dailyPayroll);
}

/** "42 %" (whole percent). */
export function formatShare(share: number): string {
  return `${Math.round(share * 100)} %`;
}

/** The one-off cost of hiring `workers` agency workers: `workers × hiringCost`; null without wages. */
export function hiringCostOf(workers: number, wages: Pick<StaffWages, "hiringCost"> | null | undefined): number | null {
  if (!wages) return null;
  return workers * wages.hiringCost;
}

/** The staff research perks in words (round 13, U-b), or null when no research gives one yet. */
export function perksText(perks: StaffPerks): string | null {
  const parts = [
    perks.hiringDiscountPercent > 0 ? `hiring ${perks.hiringDiscountPercent} % cheaper` : null,
    perks.trainingDiscountPercent > 0 ? `training ${perks.trainingDiscountPercent} % cheaper` : null,
    perks.managerCoverBonus > 0 ? `each manager covers ${perks.managerCoverBonus} more workers` : null
  ].filter((p) => p !== null);
  return parts.length > 0 ? `${parts.join(", ")}.` : null;
}

/** Parses a whole number of workers typed or slid by the player, or null. */
export function parseWorkers(text: string): number | null {
  if (text.trim() === "") return null;
  const n = Number(text);
  return Number.isInteger(n) ? n : null;
}

/** Why a hiring of `text` workers cannot be sent, or null. The server stays the authority. */
export function hireDraftError(text: string, agencyWorkers: number, pending: boolean): string | null {
  if (pending) return "A hiring is already being paid. Wait until it has settled.";
  if (agencyWorkers < 1) return "There are no agency workers to hire.";
  const n = parseWorkers(text);
  if (n === null) return "Enter a whole number of workers.";
  if (n < 1) return "Hire at least 1 worker.";
  if (n > agencyWorkers) return `You have ${formatAmount(agencyWorkers)} agency worker${agencyWorkers === 1 ? "" : "s"}.`;
  return null;
}

/** Why a retirement of `text` workers cannot be sent, or null. */
export function retireDraftError(text: string, idleWorkers: number): string | null {
  if (idleWorkers < 1) return "No staff are idle. Staff become idle when an asset is sold or a route closes.";
  const n = parseWorkers(text);
  if (n === null) return "Enter a whole number of workers.";
  if (n < 1) return "Retire at least 1 worker.";
  if (n > idleWorkers) return `You have ${formatAmount(idleWorkers)} idle worker${idleWorkers === 1 ? "" : "s"}.`;
  return null;
}

/** The stop condition of a hiring's poll: the wallet has answered, or the payment timed out. */
export function isHiringSettled(status: HiringStatus): boolean {
  return status !== "PAYMENT_PENDING";
}

const workersText = (n: number) => `${formatAmount(n)} worker${n === 1 ? "" : "s"}`;

/** What the player reads about a hiring, per status. */
export function hiringStatusText(hiring: Pick<Hiring, "status" | "workers" | "cost">): string {
  switch (hiring.status) {
    case "PAYMENT_PENDING":
      return `Paying ${formatAmount(hiring.cost)} cash to hire ${workersText(hiring.workers)}…`;
    case "HIRED":
      return `${workersText(hiring.workers)} hired: they are now permanent staff.`;
    case "REJECTED":
      return `The hiring of ${workersText(hiring.workers)} was refused: not enough cash for ${formatAmount(hiring.cost)}. Nothing changed.`;
    case "TIMED_OUT":
      return `The payment for ${workersText(hiring.workers)} took too long and was cancelled. Nothing changed; any late payment is refunded.`;
  }
}

/** The tone of a hiring's message: good once hired, bad when it failed, neutral while pending. */
export function hiringTone(status: HiringStatus): "pending" | "good" | "bad" {
  if (status === "HIRED") return "good";
  if (status === "PAYMENT_PENDING") return "pending";
  return "bad";
}
