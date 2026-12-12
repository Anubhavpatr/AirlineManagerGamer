import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { getResearchOverview } from "../api/researchApi";
import { researchKeys } from "./queryKeys";

const NONE: ReadonlyMap<string, string> = new Map();

/**
 * Research names by id, read from the research overview (`researchKeys.overview()`, the same cache
 * entry as /research), for screens that name the research a lock needs (bank, fleet catalogue).
 * Loaded only while `enabled` (something is locked); empty while loading or when the read fails,
 * and callers then show the id.
 */
export function useResearchNames(enabled: boolean): ReadonlyMap<string, string> {
  const query = useQuery({ queryKey: researchKeys.overview(), queryFn: () => getResearchOverview(), enabled });
  const items = query.data?.items;
  return useMemo(() => (items ? new Map(items.map((i) => [i.researchId, i.name])) : NONE), [items]);
}

/** "Needs the research Harbour Bank I" style sentence part: the name, or the id when unknown. */
export function researchLabel(researchId: string, names: ReadonlyMap<string, string>): string {
  return names.get(researchId) ?? researchId;
}
