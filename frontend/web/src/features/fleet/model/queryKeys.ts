/** Every React Query key and mutation key of the fleet feature. */
export const fleetKeys = {
  all: ["fleet"] as const,
  aircraft: {
    all: ["fleet", "aircraft"] as const,
    list: () => ["fleet", "aircraft", "list"] as const,
    detail: (aircraftId: string) => ["fleet", "aircraft", "detail", aircraftId] as const,
    /** The delivery poll's reads (round 6), apart from the payment poll's `detail`. */
    delivery: (aircraftId: string) => ["fleet", "aircraft", "delivery", aircraftId] as const,
    /** The aircraft as the calendar reads it (departures, round trip, utilisation). */
    schedule: (aircraftId: string) => ["fleet", "aircraft", "schedule", aircraftId] as const,
    /** What a sale would pay now. */
    saleQuote: (aircraftId: string) => ["fleet", "aircraft", "sale-quote", aircraftId] as const
  },
  /** The catalogue, for one route (`fits`, `maxWeeklyRotations`) or for none. */
  models: (routeId: string | null) => ["fleet", "models", routeId ?? "any"] as const
};

/** Mutation keys, for `useMutationState` (which aircraft have a command in flight). */
export const fleetMutations = {
  aircraftCommand: ["fleet", "aircraft", "command"] as const
};
