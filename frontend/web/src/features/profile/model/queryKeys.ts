/** Every React Query key of the profile feature. */
export const profileKeys = {
  all: ["profile"] as const,
  me: () => ["profile", "me"] as const
};
