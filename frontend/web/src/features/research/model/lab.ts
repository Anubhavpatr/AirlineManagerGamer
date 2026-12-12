import { Lab } from "../api/researchApi";

/** Cash a conversion pays: floor(rp × ratePerMille / 1000), the backend's rule (brief section A, the Lab). */
export function expectedCash(rp: number, ratePerMille: number): number {
  return Math.floor((rp * ratePerMille) / 1000);
}

/** "0.75 cash per R$" from a rate per mille. */
export function rateText(ratePerMille: number): string {
  return `${(ratePerMille / 1000).toFixed(3).replace(/0+$/, "").replace(/\.$/, "")} cash per R$`;
}

/**
 * Why the typed amount cannot be converted, or null when it can. The server stays the authority
 * (`research.lab_amount_out_of_range`, `research.lab_limit`); `balance` is the R$ balance when known.
 */
export function labDraftError(text: string, lab: Lab, balance: number | null): string | null {
  if (lab.convertedToday) return "You already converted research dollars today. The Lab opens again tomorrow (game time).";
  if (text.trim() === "") return "Enter an amount of R$.";
  const rp = Number(text);
  if (!Number.isInteger(rp) || rp <= 0) return "Enter a whole amount of R$.";
  if (rp < lab.minRp) return `Convert at least ${lab.minRp.toLocaleString("en-US")} R$.`;
  if (rp > lab.maxRp) return `Convert at most ${lab.maxRp.toLocaleString("en-US")} R$ today.`;
  if (balance !== null && rp > balance) return `You have ${balance.toLocaleString("en-US")} R$.`;
  return null;
}

/** The stop condition of a conversion's poll. */
export function isConversionSettled(status: string): boolean {
  return status === "COMPLETED" || status === "CANCELLED";
}
