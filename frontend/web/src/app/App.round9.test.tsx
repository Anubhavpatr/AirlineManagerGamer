import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import App from "./App";
import { saveSession } from "../shared/auth/session";
import * as homeApi from "../features/home/api/homeApi";
import { HomeDashboardV1 } from "../features/home/api/homeApi";
import * as progressionApi from "../features/progression/api/progressionApi";
import { points, rankingPage, standing } from "../features/progression/testing/fixtures";
import { renderWithClient } from "../shared/testing/render";

/** Round 9: /standing is routed and reached from the Home action dock and the standing badge. */
const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};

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

function mockProgression() {
  vi.spyOn(progressionApi, "getStanding").mockResolvedValue(standing());
  vi.spyOn(progressionApi, "getRanking").mockResolvedValue(rankingPage());
  vi.spyOn(progressionApi, "getCharacteristicPoints").mockResolvedValue(points());
}

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.restoreAllMocks();
});

describe("App routing: standing", () => {
  it("goes Home → Standing through the action dock", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    mockProgression();
    renderAt("/");
    fireEvent.click(await screen.findByRole("link", { name: "Standing" }));
    expect(await screen.findByRole("heading", { name: "Standing", level: 1 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/standing");
  });

  it("opens /standing on a deep link, with its three sections", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    mockProgression();
    renderAt("/standing");
    expect(await screen.findByRole("heading", { name: "Stars", level: 2 })).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Ranking", level: 2 })).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Research points", level: 2 })).toBeTruthy();
    expect(await screen.findByTestId("rank-p-3")).toBeTruthy();
  });
});
