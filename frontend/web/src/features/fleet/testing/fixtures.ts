import { RouteView } from "../../network/api/networkApi";
import { Aircraft, AircraftModel } from "../api/fleetApi";

/** Test data shared by the fleet tests (not used by the app). */
export const aircraftFixture: Aircraft = {
  aircraftId: "a-1",
  modelId: "AM-220",
  modelName: "Swift 220",
  registration: "AM-7Q3K",
  status: "IN_SERVICE",
  economy: 150,
  business: 12,
  first: 0,
  wearPercent: 12.5,
  ageBand: 1,
  assignment: null,
  pendingCheck: null,
  price: 40_000_000,
  orderedAt: "2026-12-11T10:00:00Z",
  deliveredAt: "2026-12-11T10:00:01Z",
  cancelReason: null
};

export const aircraft = (overrides: Partial<Aircraft> = {}): Aircraft => ({ ...aircraftFixture, ...overrides });

export const modelFixture: AircraftModel = {
  modelId: "AM-220",
  name: "Swift 220",
  maker: "Northwind Aero",
  rangeKm: 6_000,
  cruiseKmh: 840,
  category: 5,
  cabinUnits: 180,
  maxBusiness: 30,
  maxFirst: 12,
  price: 40_000_000,
  checkACost: 150_000,
  checkDCost: 1_200_000,
  fits: null,
  maxWeeklyRotations: null
};

export const model = (overrides: Partial<AircraftModel> = {}): AircraftModel => ({ ...modelFixture, ...overrides });

export const activeRoute = (overrides: Partial<RouteView> = {}): RouteView => ({
  routeId: "r-1",
  from: "DXB",
  to: "LHR",
  status: "ACTIVE",
  cost: 1_000_000,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-10T10:00:00Z",
  openedAt: "2026-12-10T10:00:01Z",
  ...overrides
});
