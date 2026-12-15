/** Every React Query key and mutation key of the cargo feature. `cargoKeys.all` covers them all. */
export const cargoKeys = {
  all: ["cargo"] as const,
  /** `GET /api/cargo`: the lock, the characteristics, the penalty and the routes. */
  overview: () => ["cargo", "overview"] as const,
  services: () => ["cargo", "services"] as const,
  results: (days: number) => ["cargo", "results", days] as const
};

/** Mutation keys, for `useMutationState` (which routes and services have a change in flight). */
export const cargoMutations = {
  setRate: ["cargo", "rate"] as const,
  changeService: ["cargo", "service"] as const
};
