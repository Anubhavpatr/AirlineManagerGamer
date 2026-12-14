/**
 * Every React Query key and mutation key of the services feature. Root first, then resource, so
 * `servicesKeys.all` invalidates the player's settings and the catalogue.
 */
export const servicesKeys = {
  all: ["services"] as const,
  /** `GET /api/operations/services`: the player's settings, points and cost. */
  overview: () => ["services", "overview"] as const,
  /** `GET /api/operations/services/catalogue`: static numbers for the preview. */
  catalogue: () => ["services", "catalogue"] as const
};

/** Mutation keys, for `useMutationState` (which service has a change in flight). */
export const servicesMutations = {
  change: ["services", "change"] as const
};
