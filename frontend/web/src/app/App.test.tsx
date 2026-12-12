import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import App from "./App";
import { saveSession } from "../shared/auth/session";
import * as homeApi from "../features/home/api/homeApi";
import { HomeDashboardV1 } from "../features/home/api/homeApi";
import * as profileApi from "../features/profile/api/profileApi";
import * as networkApi from "../features/network/api/networkApi";
import * as fleetApi from "../features/fleet/api/fleetApi";
import { RouteView } from "../features/network/api/networkApi";
import { toRouteExpectation } from "./App";
import * as worldApi from "../features/network/api/worldApi";
import { hub } from "../features/network/testing/fixtures";
import { renderWithClient } from "../shared/testing/render";

const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};
const activeRoute: RouteView = {
  routeId: "r-1",
  from: "DXB",
  to: "LHR",
  status: "ACTIVE",
  cost: 1_000,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-11T10:00:00Z",
  openedAt: "2026-12-11T10:00:01Z"
};
const homeRoute = { id: "r-1", from: "DXB", to: "LHR", fromLat: 25.25, fromLon: 55.36, toLat: 51.47, toLon: -0.45 };
const profile = { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1, createdAt: "2026-12-11T10:00:00Z" };

function CurrentPath() {
  return <div data-testid="path">{useLocation().pathname}</div>;
}

function renderAt(path: string) {
  return renderWithClient(
    <MemoryRouter initialEntries={[path]}>
      <App />
      <CurrentPath />
    </MemoryRouter>
  );
}

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.restoreAllMocks();
});

describe("App routing and auth guard", () => {
  it("shows login on every path without a session", () => {
    renderAt("/profile");
    expect(screen.getByRole("heading", { name: "Airline Manager" })).toBeTruthy();
    expect(screen.queryByLabelText("Display name")).toBeNull();
  });

  it("opens the Profile page on a deep link with a session", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    renderAt("/profile");

    expect(await screen.findByLabelText("Display name")).toBeTruthy();
  });

  it("sends an unknown path to Home", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    renderAt("/no/such/page");

    expect(await screen.findByTestId("player-name")).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/");
  });

  it("goes Home → Profile → save → Home with the new name shown at once", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard); // read model still stale
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    vi.spyOn(profileApi, "updateMyProfile").mockResolvedValue({ ...profile, displayName: "Sky Captain" });
    renderAt("/");

    fireEvent.click((await screen.findByTestId("player-name")).closest("a")!);
    fireEvent.change(await screen.findByLabelText("Display name"), { target: { value: "Sky Captain" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));

    await waitFor(() => expect(screen.getByTestId("path").textContent).toBe("/"));
    expect((await screen.findByTestId("player-name")).textContent).toBe("Sky Captain");
  });

  it("goes back Home from the Profile page without saving", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const update = vi.spyOn(profileApi, "updateMyProfile");
    renderAt("/profile");

    fireEvent.click(await screen.findByRole("link", { name: /Back to Home/ }));

    expect((await screen.findByTestId("player-name")).textContent).toBe("pilot1");
    expect(update).not.toHaveBeenCalled();
  });

  it("returns to login from any page on log out", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    renderAt("/");

    fireEvent.click(await screen.findByRole("button", { name: "Log out" }));
    expect(screen.getByRole("heading", { name: "Airline Manager" })).toBeTruthy();
    expect(sessionStorage.length).toBe(0);
  });

  it("forgets every cached server answer on log out, so the next player starts clean", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    const { client } = renderAt("/");
    await screen.findByTestId("player-name");
    client.setQueryData(["probe"], "pilot1's data");

    fireEvent.click(screen.getByRole("button", { name: "Log out" }));
    expect(client.getQueryCache().getAll()).toHaveLength(0);
  });

  it("guards /network: login without a session", () => {
    renderAt("/network");
    expect(screen.getByRole("heading", { name: "Airline Manager" })).toBeTruthy();
    expect(screen.queryByRole("heading", { name: "Route network" })).toBeNull();
  });

  it("opens /network on a deep link with a session", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
    renderAt("/network");

    expect(await screen.findByRole("heading", { name: "Route network" })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/network");
  });

  it("goes Home → Network via the action dock, closes a route, and Home waits until it is gone", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    const withRoute = { ...dashboard, routes: [homeRoute] };
    const home = vi
      .spyOn(homeApi, "getHomeDashboard")
      .mockResolvedValueOnce(withRoute) // first visit
      .mockResolvedValueOnce(withRoute) // read model not caught up yet
      .mockResolvedValue(dashboard);
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([activeRoute]);
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
    vi.spyOn(networkApi, "closeRoute").mockResolvedValue(undefined);
    renderAt("/");

    expect(await screen.findByRole("img", { name: "1 route: DXB to LHR" })).toBeTruthy();
    fireEvent.click(screen.getByRole("link", { name: "Network" }));
    fireEvent.click(await screen.findByRole("button", { name: "Close route DXB to LHR" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, close it" }));
    await screen.findByText("Closed");
    fireEvent.click(screen.getByRole("link", { name: /Back to Home/ }));

    expect(await screen.findByRole("img", { name: "No routes" }, { timeout: 3000 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/");
    expect(home).toHaveBeenCalledTimes(3);
  });
});

describe("App: /fleet", () => {
  it("guards /fleet: login without a session", () => {
    const list = vi.spyOn(fleetApi, "listAircraft");
    renderAt("/fleet");
    expect(screen.getByRole("heading", { name: "Airline Manager" })).toBeTruthy();
    expect(screen.queryByRole("heading", { name: "Fleet" })).toBeNull();
    expect(list).not.toHaveBeenCalled();
  });

  it("opens /fleet on a deep link with a session", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    vi.spyOn(fleetApi, "listModels").mockResolvedValue([]);
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderAt("/fleet");

    expect(await screen.findByRole("heading", { name: "Fleet", level: 1 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/fleet");
  });

  it("goes Home → Fleet via the action dock and back", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, fleet: { aircraft: 0, unassigned: 0 } });
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    vi.spyOn(fleetApi, "listModels").mockResolvedValue([]);
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderAt("/");

    fireEvent.click(await screen.findByRole("link", { name: /^Fleet/ }));
    expect(await screen.findByRole("heading", { name: "Fleet", level: 1 })).toBeTruthy();
    fireEvent.click(screen.getByRole("link", { name: /Back to Home/ }));
    expect(await screen.findByTestId("player-name")).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/");
  });
});

describe("toRouteExpectation", () => {
  it("expects opened routes present and closed ones gone, an opened-then-closed route gone", () => {
    expect(toRouteExpectation({ opened: ["a", "b"], closed: ["b", "c"] })).toEqual({ present: ["a"], absent: ["b", "c"] });
  });
});

describe("App: /hubs and /network/new", () => {
  function mockWorld() {
    vi.spyOn(worldApi, "listContinents").mockResolvedValue([]);
  }

  it.each(["/hubs", "/network/new"])("guards %s: login without a session, nothing loaded", (path) => {
    const hubs = vi.spyOn(networkApi, "listHubs");
    const continents = vi.spyOn(worldApi, "listContinents");
    renderAt(path);
    expect(screen.getByRole("heading", { name: "Airline Manager" })).toBeTruthy();
    expect(screen.queryByRole("heading", { name: "Hubs" })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Open a new route" })).toBeNull();
    expect(hubs).not.toHaveBeenCalled();
    expect(continents).not.toHaveBeenCalled();
  });

  it("opens /hubs on a deep link with a session", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
    mockWorld();
    renderAt("/hubs");

    expect(await screen.findByRole("heading", { name: "Hubs", level: 1 })).toBeTruthy();
    expect(await screen.findByTestId("hub-h-1")).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/hubs");
  });

  it("opens /network/new on a deep link with a session", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    mockWorld();
    renderAt("/network/new");

    expect(await screen.findByRole("heading", { name: "Open a new route", level: 1 })).toBeTruthy();
    expect(await screen.findByText(/From your hub/)).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/network/new");
  });

  it("goes Home → first-hub call to action → /hubs", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, hubs: [] });
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([]);
    mockWorld();
    renderAt("/");

    fireEvent.click(await screen.findByRole("link", { name: "Choose your first hub (free)" }));
    expect(await screen.findByRole("heading", { name: "Choose your first hub (free)" })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/hubs");
  });

  it("goes Network → Open a new route → /network/new", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    mockWorld();
    renderAt("/network");

    fireEvent.click(await screen.findByRole("link", { name: "Open a new route" }));
    expect(await screen.findByRole("heading", { name: "Open a new route", level: 1 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/network/new");
  });
});
