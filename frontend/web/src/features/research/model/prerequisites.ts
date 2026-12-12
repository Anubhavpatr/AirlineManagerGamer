import { ResearchItem } from "../api/researchApi";

type Named = Pick<ResearchItem, "researchId" | "name" | "status">;

/** A research id's name from the tree, or the id itself when the tree does not have it (e.g. not loaded). */
export function researchName(id: string, byId: ReadonlyMap<string, Named>): string {
  return byId.get(id)?.name ?? id;
}

export function indexById<T extends Named>(items: readonly T[]): Map<string, T> {
  return new Map(items.map((i) => [i.researchId, i]));
}

/** "A", "A and B", "A, B and C". */
export function joinNames(names: readonly string[]): string {
  if (names.length <= 1) return names[0] ?? "";
  return `${names.slice(0, -1).join(", ")} and ${names[names.length - 1]}`;
}

/** The prerequisites that are not DONE yet (an id the tree does not know counts as missing). */
export function missingPrerequisites(prerequisites: readonly string[], byId: ReadonlyMap<string, Named>): string[] {
  return prerequisites.filter((id) => byId.get(id)?.status !== "DONE");
}

/**
 * The prerequisite sentence of a research, by name:
 * none → "No prerequisites"; all done → "Needed A and B (done)"; some missing → "Needs A and B first"
 * naming only the missing ones.
 */
export function prerequisiteText(prerequisites: readonly string[], byId: ReadonlyMap<string, Named>): string {
  if (prerequisites.length === 0) return "No prerequisites";
  const missing = missingPrerequisites(prerequisites, byId);
  if (missing.length === 0) return `Needed ${joinNames(prerequisites.map((id) => researchName(id, byId)))} (done)`;
  return `Needs ${joinNames(missing.map((id) => researchName(id, byId)))} first`;
}
