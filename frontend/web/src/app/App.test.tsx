import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import App from "./App";
import { saveSession } from "../shared/auth/session";
import * as homeApi from "../features/home/api/homeApi";
import { HomeDashboardV1 } from "../features/home/api/homeApi";
import * as profileApi from "../features/profile/api/profileApi";

const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};
const profile = { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1, createdAt: "2026-12-11T10:00:00Z" };

function CurrentPath() {
  return <div data-testid="path">{useLocation().pathname}</div>;
}

function renderAt(path: string) {
  render(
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
});
