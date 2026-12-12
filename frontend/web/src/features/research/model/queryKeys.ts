/**
 * Every React Query key and mutation key of the research feature. Root first, then resource, then
 * kind, then parameters, so `researchKeys.all` invalidates the tree, the lab and every poll.
 */
export const researchKeys = {
  all: ["research"] as const,
  /** `GET /research`: profile, active research, totals and the tree. Other features (bank, fleet) read names from it. */
  overview: () => ["research", "overview"] as const,
  items: {
    all: ["research", "items"] as const,
    /** The active research's poll (`GET /research/{id}`). */
    poll: (researchId: string) => ["research", "items", "poll", researchId] as const
  },
  lab: {
    all: ["research", "lab"] as const,
    terms: () => ["research", "lab", "terms"] as const,
    /** A conversion's poll (`GET /research/lab/conversions/{id}`). */
    conversion: (conversionId: string) => ["research", "lab", "conversion", conversionId] as const
  }
};

/** Mutation keys, for `useMutationState` (a start or a conversion in flight). */
export const researchMutations = {
  start: ["research", "start"] as const,
  convert: ["research", "lab", "convert"] as const
};
