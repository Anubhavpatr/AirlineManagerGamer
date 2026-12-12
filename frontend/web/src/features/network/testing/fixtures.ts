import { Audit, AuditResult, Hub, HubQuote, RouteQuote, RouteView } from "../api/networkApi";
import { Continent, Country, MarketAirport } from "../api/worldApi";

/** Test data for the network tests only (imported by *.test.ts(x) files, dropped from the bundle). */

export const marketAirport = (overrides: Partial<MarketAirport> & Pick<MarketAirport, "iata">): MarketAirport => ({
  name: `${overrides.iata} Airport`,
  city: "Somewhere",
  countryCode: "GB",
  countryName: "United Kingdom",
  continent: "EU",
  latitude: 51,
  longitude: 0,
  runwayMeters: 3_000,
  runwayCategory: 8,
  annualPassengers: 10_000_000,
  trafficStars: 2,
  taxPerFlight: 1_000,
  ...overrides
});

export const DXB = marketAirport({
  iata: "DXB",
  name: "Dubai International",
  city: "Dubai",
  countryCode: "AE",
  countryName: "United Arab Emirates",
  continent: "AS",
  annualPassengers: 87_000_000,
  trafficStars: 5,
  taxPerFlight: 4_850
});
export const LHR = marketAirport({ iata: "LHR", name: "Heathrow", city: "London", annualPassengers: 79_000_000, trafficStars: 5, taxPerFlight: 4_450 });
export const LGW = marketAirport({ iata: "LGW", name: "Gatwick", city: "London", annualPassengers: 41_000_000, trafficStars: 4, taxPerFlight: 2_550 });
export const MAN = marketAirport({ iata: "MAN", name: "Manchester", city: "Manchester", annualPassengers: 28_000_000, trafficStars: 3, taxPerFlight: 1_900 });
export const INV = marketAirport({ iata: "INV", name: "Inverness", city: "Inverness", annualPassengers: 900_000, trafficStars: 1, taxPerFlight: 545, runwayCategory: 5 });

export const CONTINENTS: Continent[] = [
  { code: "AS", name: "Asia", countries: 14, airports: 61 },
  { code: "EU", name: "Europe", countries: 22, airports: 70 }
];
export const EU_COUNTRIES: Country[] = [
  { code: "FR", name: "France", continent: "EU", airports: 6 },
  { code: "GB", name: "United Kingdom", continent: "EU", airports: 4 }
];

export const hub = (overrides: Partial<Hub> = {}): Hub => ({
  hubId: "h-1",
  iata: "DXB",
  name: "Dubai International",
  city: "Dubai",
  countryCode: "AE",
  status: "ACTIVE",
  price: 0,
  free: true,
  runwayCategory: 10,
  annualPassengers: 87_000_000,
  taxPerFlight: 4_850,
  routeCount: 0,
  totalRouteKm: 0,
  cancelReason: null,
  requestedAt: "2026-12-12T10:00:00Z",
  activeAt: "2026-12-12T10:00:00Z",
  ...overrides
});

export const hubQuote = (iata: string, price: number, free = false): HubQuote => ({ iata, price, free, hubsOwned: free ? 0 : 1 });

export const routeQuote = (to: string, overrides: Partial<RouteQuote> = {}): RouteQuote => ({
  from: "DXB",
  to,
  distanceKm: 5_492,
  grossPrice: 599_200,
  discountPercent: 70,
  price: 179_760,
  routesOpenedAtHub: 0,
  nextDiscountPercent: 60,
  ...overrides
});

export const auditResult = (overrides: Partial<AuditResult> = {}): AuditResult => ({
  distanceKm: 5_492,
  routeCategory: 8,
  trafficStars: 5,
  taxPerFlight: 4_450,
  demandEconomy: 1_960,
  demandBusiness: 368,
  demandFirst: 122,
  grossPrice: 599_200,
  discountPercent: 70,
  price: 179_760,
  ...overrides
});

export const audit = (overrides: Partial<Audit> = {}): Audit => ({
  auditId: "a-1",
  from: "DXB",
  to: "LHR",
  status: "COMPLETED",
  cost: 50_000,
  cancelReason: null,
  requestedAt: "2026-12-12T10:00:00Z",
  completedAt: "2026-12-12T10:00:01Z",
  result: auditResult(),
  ...overrides
});

export const routeView = (overrides: Partial<RouteView> = {}): RouteView => ({
  routeId: "r-1",
  from: "DXB",
  to: "LHR",
  status: "ACTIVE",
  cost: 179_760,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-12T10:00:00Z",
  openedAt: "2026-12-12T10:00:01Z",
  hubId: "h-1",
  grossCost: 599_200,
  discountPercent: 70,
  ...overrides
});
