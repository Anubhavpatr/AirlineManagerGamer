import { HomeDashboardV1 } from "../api/homeApi";

/**
 * Route changes the player made moments ago on another page. The Home read model catches up within
 * about a second, so Home keeps reloading (useHomeDashboard) until it shows them, then stops.
 */
export interface RouteExpectation {
  /** Route ids that are ACTIVE now and must be on the globe. */
  present: string[];
  /** Route ids that were closed and must be gone. */
  absent: string[];
}

export function hasRouteExpectation(expectation: RouteExpectation | null | undefined): expectation is RouteExpectation {
  return !!expectation && (expectation.present.length > 0 || expectation.absent.length > 0);
}

export function meetsRouteExpectation(dashboard: HomeDashboardV1, expectation: RouteExpectation): boolean {
  const shown = new Set(dashboard.routes.map((r) => r.id));
  return expectation.present.every((id) => shown.has(id)) && expectation.absent.every((id) => !shown.has(id));
}
