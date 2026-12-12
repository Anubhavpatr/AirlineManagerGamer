/**
 * How a class's offer compares with its demand (decision 6 of docs/decisions/agent-opsui.md):
 * - `over`: more seats than passengers (empty seats cost money);
 * - `healthy`: demand at or above offer by at most HEALTHY_MARGIN (a small margin is left);
 * - `unmet`: demand above offer by more than HEALTHY_MARGIN (passengers left behind);
 * - `none`: no demand and no seats.
 */
export type OfferLevel = "over" | "healthy" | "unmet" | "none";

/** Demand may exceed offer by up to 10 % and still be healthy. */
export const HEALTHY_MARGIN = 0.1;

export function offerLevel(demandPerDay: number, offeredSeatsPerDay: number): OfferLevel {
  if (demandPerDay <= 0 && offeredSeatsPerDay <= 0) return "none";
  if (offeredSeatsPerDay > demandPerDay) return "over";
  return demandPerDay <= offeredSeatsPerDay * (1 + HEALTHY_MARGIN) ? "healthy" : "unmet";
}

export const OFFER_LEVEL_LABELS: Record<OfferLevel, string> = {
  over: "Offer above demand",
  healthy: "Healthy",
  unmet: "Demand unmet",
  none: "No demand, no seats"
};

/** Bar lengths for the chart: both figures as a share (0..1) of the larger one. */
export function barShares(demandPerDay: number, offeredSeatsPerDay: number): { demand: number; offer: number } {
  const top = Math.max(demandPerDay, offeredSeatsPerDay);
  if (top <= 0) return { demand: 0, offer: 0 };
  return { demand: Math.max(0, demandPerDay) / top, offer: Math.max(0, offeredSeatsPerDay) / top };
}
