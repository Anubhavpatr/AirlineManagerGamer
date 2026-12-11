import { HomeDashboardV1 } from "../api/homeApi";

/**
 * Orthographic globe maths for RouteGlobe. Pure functions: no React, no DOM, easy to test.
 * Coordinates are degrees; screen space is a SIZE×SIZE viewBox with the globe of radius R centred.
 */
export type GlobeRoute = HomeDashboardV1["routes"][number];
export interface LatLon {
  lat: number;
  lon: number;
}
export interface ScreenPoint {
  x: number;
  y: number;
}

export const SIZE = 360;
export const R = 160;
/** Europe / Middle East / Africa: the view without routes. */
export const DEFAULT_CENTER: LatLon = { lat: 25, lon: 30 };
/** Never look straight down at a pole: the graticule turns into a star. */
const MAX_CENTER_LAT = 55;
const ARC_STEPS = 48;

const rad = (deg: number) => (deg * Math.PI) / 180;
const deg = (r: number) => (r * 180) / Math.PI;
type Vec = [number, number, number];

function toVec({ lat, lon }: LatLon): Vec {
  const φ = rad(lat), λ = rad(lon);
  return [Math.cos(φ) * Math.cos(λ), Math.cos(φ) * Math.sin(λ), Math.sin(φ)];
}

function toLatLon([x, y, z]: Vec): LatLon {
  return { lat: deg(Math.atan2(z, Math.hypot(x, y))), lon: deg(Math.atan2(y, x)) };
}

/**
 * Turns the globe so the network is in view: the centre is the mean direction of every airport.
 * Falls back to the default view without routes or when airports cancel out (e.g. antipodes).
 */
export function centerFor(routes: GlobeRoute[]): LatLon {
  const sum: Vec = [0, 0, 0];
  for (const r of routes) {
    for (const p of [toVec({ lat: r.fromLat, lon: r.fromLon }), toVec({ lat: r.toLat, lon: r.toLon })]) {
      sum[0] += p[0];
      sum[1] += p[1];
      sum[2] += p[2];
    }
  }
  if (Math.hypot(...sum) < 1e-6 * Math.max(1, routes.length)) return DEFAULT_CENTER;
  const c = toLatLon(sum);
  return { lat: Math.max(-MAX_CENTER_LAT, Math.min(MAX_CENTER_LAT, c.lat)), lon: c.lon };
}

/** Screen position, or null when the point is on the far side of the globe. `lift` > 1 raises it. */
export function project(point: LatLon, center: LatLon, lift = 1): ScreenPoint | null {
  const φ = rad(point.lat), λ = rad(point.lon), φ0 = rad(center.lat), λ0 = rad(center.lon);
  const cosc = Math.sin(φ0) * Math.sin(φ) + Math.cos(φ0) * Math.cos(φ) * Math.cos(λ - λ0);
  if (cosc < 0) return null;
  const r = R * lift;
  return {
    x: SIZE / 2 + r * Math.cos(φ) * Math.sin(λ - λ0),
    y: SIZE / 2 - r * (Math.cos(φ0) * Math.sin(φ) - Math.sin(φ0) * Math.cos(φ) * Math.cos(λ - λ0))
  };
}

const fmt = (p: ScreenPoint) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`;

/** Splits a run of points into SVG path data, breaking wherever a point is hidden. */
function visibleRuns(points: Array<ScreenPoint | null>): string[] {
  const runs: string[] = [];
  let run: ScreenPoint[] = [];
  const flush = () => {
    if (run.length >= 2) runs.push(`M${run.map(fmt).join(" L")}`);
    run = [];
  };
  for (const p of points) {
    if (p) run.push(p);
    else flush();
  }
  flush();
  return runs;
}

/**
 * The great-circle arc of a route, slightly raised in the middle so it reads as a flight, as SVG
 * path data. A route with an end on the far side is drawn up to the horizon; one entirely hidden
 * gives no path.
 */
export function arcPaths(route: GlobeRoute, center: LatLon): string[] {
  const a = toVec({ lat: route.fromLat, lon: route.fromLon });
  const b = toVec({ lat: route.toLat, lon: route.toLon });
  const dot = Math.max(-1, Math.min(1, a[0] * b[0] + a[1] * b[1] + a[2] * b[2]));
  const ω = Math.acos(dot);
  const sinω = Math.sin(ω);
  if (ω < 1e-9) return []; // same point: nothing to draw
  const height = Math.min(0.18, 0.05 + ω * 0.06);
  const points: Array<ScreenPoint | null> = [];
  for (let i = 0; i <= ARC_STEPS; i++) {
    const t = i / ARC_STEPS;
    // Slerp; for (near) antipodes there is no unique great circle, so fall back to a straight blend.
    const wa = sinω > 1e-6 ? Math.sin((1 - t) * ω) / sinω : 1 - t;
    const wb = sinω > 1e-6 ? Math.sin(t * ω) / sinω : t;
    const v: Vec = [wa * a[0] + wb * b[0], wa * a[1] + wb * b[1], wa * a[2] + wb * b[2]];
    if (Math.hypot(...v) < 1e-9) {
      points.push(null);
      continue;
    }
    points.push(project(toLatLon(v), center, 1 + height * Math.sin(Math.PI * t)));
  }
  return visibleRuns(points);
}

/** The airports at either end of any route, once each, with their position if visible. */
export function airportsOf(routes: GlobeRoute[], center: LatLon): Array<{ iata: string; at: ScreenPoint | null }> {
  const seen = new Map<string, ScreenPoint | null>();
  for (const r of routes) {
    if (!seen.has(r.from)) seen.set(r.from, project({ lat: r.fromLat, lon: r.fromLon }, center));
    if (!seen.has(r.to)) seen.set(r.to, project({ lat: r.toLat, lon: r.toLon }, center));
  }
  return [...seen].map(([iata, at]) => ({ iata, at }));
}

/** Parallels every 30° and meridians every 30°, as seen from `center`. */
export function graticule(center: LatLon): string[] {
  const lines: string[] = [];
  for (let lat = -60; lat <= 60; lat += 30) {
    lines.push(...visibleRuns(Array.from({ length: 73 }, (_, i) => project({ lat, lon: -180 + i * 5 }, center))));
  }
  for (let lon = -180; lon < 180; lon += 30) {
    lines.push(...visibleRuns(Array.from({ length: 37 }, (_, i) => project({ lat: -90 + i * 5, lon }, center))));
  }
  return lines;
}
