import { Tier } from "../api/progressionApi";

/**
 * Every React Query key and mutation key of the progression feature. Root first, then resource,
 * then kind, then parameters, so `progressionKeys.ranking.all` covers every tier and page.
 */
export const progressionKeys = {
  all: ["progression"] as const,
  standing: () => ["progression", "standing"] as const,
  ranking: {
    all: ["progression", "ranking"] as const,
    /** `tier` null = all tiers. */
    page: (tier: Tier | null, page: number) => ["progression", "ranking", tier ?? "ALL", page] as const
  },
  points: () => ["progression", "points"] as const
};

/** Mutation keys, for `useMutationState`. */
export const progressionMutations = {
  allocate: ["progression", "points", "allocate"] as const
};
