/**
 * Every React Query key and mutation key of the operations feature. Root first, then resource, then
 * kind, then parameters, so a prefix invalidates everything below it (e.g.
 * `operationsKeys.routes.all` the market list and every route detail after a fare change).
 */
export const operationsKeys = {
  all: ["operations"] as const,
  routes: {
    all: ["operations", "routes"] as const,
    list: () => ["operations", "routes", "list"] as const,
    detail: (routeId: string) => ["operations", "routes", "detail", routeId] as const
  },
  studies: {
    all: ["operations", "studies"] as const,
    detail: (studyId: string) => ["operations", "studies", "detail", studyId] as const
  },
  results: {
    all: ["operations", "results"] as const,
    list: (days: number) => ["operations", "results", "list", days] as const
  },
  /** Round 9: values, research points, bonuses and the spending level (one read model). */
  characteristics: () => ["operations", "characteristics"] as const
};

/** Mutation keys, for `useMutationState` (which routes have a fare change or a study in flight). */
export const operationsMutations = {
  setFares: ["operations", "routes", "fares"] as const,
  requestStudy: ["operations", "studies", "request"] as const,
  setSpending: ["operations", "spending"] as const
};

/**
 * Round 12 (brief M-c, Part 3): the structural forecast of operations. Under the `operations` root,
 * so `operationsKeys.all` covers it too; shown on the Bank page.
 */
export const forecastKeys = {
  all: ["operations", "forecast"] as const,
  current: () => ["operations", "forecast", "current"] as const
};
