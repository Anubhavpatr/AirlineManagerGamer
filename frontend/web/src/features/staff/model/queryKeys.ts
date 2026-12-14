/**
 * Every React Query key and mutation key of the staff feature. Root first, then resource, then
 * kind, then parameters, so `staffKeys.all` invalidates the read model and every hiring and training poll.
 */
export const staffKeys = {
  all: ["staff"] as const,
  /** `GET /api/staff`: the workforce read model. */
  overview: () => ["staff", "overview"] as const,
  hiring: {
    all: ["staff", "hiring"] as const,
    /** A hiring's poll (`GET /api/staff/hiring/{requestId}`). */
    poll: (requestId: string) => ["staff", "hiring", "poll", requestId] as const
  },
  /** Round 12: a training's poll (`GET /api/staff/training/{requestId}`). */
  training: {
    all: ["staff", "training"] as const,
    poll: (requestId: string) => ["staff", "training", "poll", requestId] as const
  }
};

/** Mutation keys, for `useMutationState` (a hiring or a retirement in flight). */
export const staffMutations = {
  hire: ["staff", "hire"] as const,
  retire: ["staff", "retire"] as const,
  train: ["staff", "train"] as const
};
