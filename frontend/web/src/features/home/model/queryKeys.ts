/** Every React Query key of the home feature. Other features invalidate `homeKeys.all` after a write the dashboard shows. */
export const homeKeys = {
  all: ["home"] as const,
  dashboard: () => ["home", "dashboard"] as const
};
