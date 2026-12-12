/**
 * Every React Query key and mutation key of the network feature (network-service and the world
 * reference data it browses). Root first, then resource, then kind, then parameters, so a prefix
 * invalidates everything below it (e.g. `networkKeys.routes.quotes()` every route quote).
 */
export const networkKeys = {
  all: ["network"] as const,
  routes: {
    all: ["network", "routes"] as const,
    list: () => ["network", "routes", "list"] as const,
    detail: (routeId: string) => ["network", "routes", "detail", routeId] as const,
    quotes: () => ["network", "routes", "quote"] as const,
    quote: (from: string, to: string) => ["network", "routes", "quote", from, to] as const
  },
  hubs: {
    all: ["network", "hubs"] as const,
    list: () => ["network", "hubs", "list"] as const,
    /** A pending hub as read while polling (there is no GET /hubs/{id}: read through the list). */
    detail: (hubId: string) => ["network", "hubs", "detail", hubId] as const,
    quotes: () => ["network", "hubs", "quote"] as const,
    quote: (iata: string) => ["network", "hubs", "quote", iata] as const
  },
  audits: {
    all: ["network", "audits"] as const,
    list: (from: string, to: string) => ["network", "audits", "list", from, to] as const,
    detail: (auditId: string) => ["network", "audits", "detail", auditId] as const
  }
};

/** Mutation keys, for `useMutationState` (e.g. which routes have a close in flight). */
export const networkMutations = {
  closeRoute: ["network", "routes", "close"] as const
};

export const worldKeys = {
  all: ["world"] as const,
  continents: () => ["world", "continents"] as const,
  countries: (continent: string) => ["world", "countries", continent] as const,
  airports: (countryCode: string) => ["world", "airports", countryCode] as const,
  search: (q: string) => ["world", "search", q] as const
};
