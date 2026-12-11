import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { RouteGlobe } from "./RouteGlobe";
import { arcPaths, centerFor, DEFAULT_CENTER, GlobeRoute, project } from "./globeGeometry";

const DXB = { iata: "DXB", lat: 25.25, lon: 55.36 };
const LHR = { iata: "LHR", lat: 51.47, lon: -0.45 };
const JFK = { iata: "JFK", lat: 40.64, lon: -73.78 };
const SIN = { iata: "SIN", lat: 1.36, lon: 103.99 };
const SYD = { iata: "SYD", lat: -33.94, lon: 151.18 };
const SCL = { iata: "SCL", lat: -33.39, lon: -70.79 };

type Port = typeof DXB;
const route = (id: string, a: Port, b: Port): GlobeRoute => ({
  id,
  from: a.iata,
  to: b.iata,
  fromLat: a.lat,
  fromLon: a.lon,
  toLat: b.lat,
  toLon: b.lon
});

const arcsOf = (container: HTMLElement, id: string) => container.querySelectorAll(`path[data-route-id="${id}"]`);
const airportCodes = (container: HTMLElement) => [...container.querySelectorAll("g[data-airport]")].map((g) => g.getAttribute("data-airport"));

afterEach(cleanup);

describe("RouteGlobe", () => {
  it("shows an empty globe without routes", () => {
    const { container } = render(<RouteGlobe routes={[]} />);
    expect(screen.getByText("No routes yet")).toBeTruthy();
    expect(screen.getByRole("img", { name: "No routes" })).toBeTruthy();
    expect(container.querySelectorAll("path[data-route-id]")).toHaveLength(0);
  });

  it("draws one route as an arc with a dot and IATA label at each end", () => {
    const { container } = render(<RouteGlobe routes={[route("r1", DXB, LHR)]} />);

    expect(arcsOf(container, "r1")).toHaveLength(1);
    expect(airportCodes(container)).toEqual(["DXB", "LHR"]);
    expect(screen.getByRole("img", { name: "1 route: DXB to LHR" })).toBeTruthy();
    expect(screen.queryByText("No routes yet")).toBeNull();
  });

  it("draws many routes and labels a shared airport once", () => {
    const routes = [route("r1", DXB, LHR), route("r2", DXB, SIN), route("r3", LHR, JFK)];
    const { container } = render(<RouteGlobe routes={routes} />);

    for (const r of routes) expect(arcsOf(container, r.id).length).toBeGreaterThan(0);
    expect(airportCodes(container).sort()).toEqual(["DXB", "JFK", "LHR", "SIN"]);
    expect(container.querySelectorAll("text")).toHaveLength(4);
    expect(screen.getByRole("img").getAttribute("aria-label")).toBe("3 routes: DXB to LHR, DXB to SIN, LHR to JFK");
  });

  it("runs an arc to the horizon when one end is on the far side", () => {
    // Most of the network is around Europe/Asia, so Santiago ends up behind the globe.
    const routes = [route("r1", DXB, LHR), route("r2", DXB, SIN), route("r3", SIN, SYD), route("far", SYD, SCL)];
    const center = centerFor(routes);
    expect(project({ lat: SCL.lat, lon: SCL.lon }, center)).toBeNull();

    const { container } = render(<RouteGlobe routes={routes} />);
    expect(arcsOf(container, "far").length).toBeGreaterThan(0);
    expect(airportCodes(container)).not.toContain("SCL");
    expect(airportCodes(container)).toContain("SYD");
  });
});

describe("globeGeometry", () => {
  it("faces the network, or the default view without routes", () => {
    expect(centerFor([])).toEqual(DEFAULT_CENTER);
    const c = centerFor([route("r1", DXB, LHR)]);
    expect(c.lat).toBeGreaterThan(25);
    expect(c.lat).toBeLessThan(52);
    expect(c.lon).toBeGreaterThan(-1);
    expect(c.lon).toBeLessThan(56);
  });

  it("produces finite paths even for an antipodal pair, and nothing for a zero-length route", () => {
    const a = { iata: "AAA", lat: 0, lon: 0 };
    const b = { iata: "BBB", lat: 0, lon: 180 };
    for (const d of arcPaths(route("anti", a, b), DEFAULT_CENTER)) expect(d).not.toMatch(/NaN/);
    expect(arcPaths(route("same", a, a), DEFAULT_CENTER)).toEqual([]);
  });

  it("draws nothing for a route entirely on the far side", () => {
    expect(arcPaths(route("hidden", SYD, SCL), { lat: 40, lon: 10 })).toEqual([]);
  });
});
