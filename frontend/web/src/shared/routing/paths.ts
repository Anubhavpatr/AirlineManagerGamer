/** Every client-side route in one place, so features link to each other without hard-coded strings. */
export const paths = {
  home: "/",
  profile: "/profile",
  network: "/network",
  newRoute: "/network/new",
  hubs: "/hubs",
  fleet: "/fleet",
  operations: "/operations",
  research: "/research",
  bank: "/bank",
  standing: "/standing",
  staff: "/staff",
  services: "/services",
  cargo: "/cargo"
} as const;
