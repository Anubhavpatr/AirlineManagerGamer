import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { renderWithClient } from "../../../shared/testing/render";
import * as homeApi from "../api/homeApi";
import { HomeDashboardV1 } from "../api/homeApi";
import { HomePage } from "./HomePage";

/** Round 9: stars and tier badge, ranking with its 7-day trend, the 7-day structural profit strip; all optional. */
const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 2 },
  airline: null,
  wallet: { cash: 1, credits: 1, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};

const operations = { gameDay: "2066-09-11", revenue: 50_000, costs: 30_000, profit: 20_000, unpaid: false };
const days = [
  { gameDay: "2066-09-05", profit: 15_000, structuralProfit: 12_000 },
  { gameDay: "2066-09-06", profit: -2_000, structuralProfit: null },
  { gameDay: "2066-09-07", profit: 20_000, structuralProfit: -5_000 }
];

function renderHome(data: HomeDashboardV1) {
  vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(data);
  return renderWithClient(
    <MemoryRouter>
      <HomePage onLogout={() => {}} />
    </MemoryRouter>
  );
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("HomePage: standing (round 9)", () => {
  it("absent blocks: 'no stars yet', no ranking, no strip; the dock links to /standing", async () => {
    renderHome(dashboard);
    const badge = await screen.findByTestId("stars-badge");
    expect(badge.textContent).toBe("no stars yet");
    expect(screen.queryByTestId("home-ranking")).toBeNull();
    expect(screen.queryByTestId("home-strip")).toBeNull();
    expect(screen.getByRole("link", { name: "Standing: no stars yet" }).getAttribute("href")).toBe("/standing");
    expect(screen.getByRole("link", { name: "Standing" }).getAttribute("href")).toBe("/standing");
  });

  it("a null block and 0 stars both read 'no stars yet'", async () => {
    renderHome({ ...dashboard, standing: null, operations: { ...operations, lastSevenDays: null } });
    expect((await screen.findByTestId("stars-badge")).textContent).toBe("no stars yet");
    cleanup();
    renderHome({ ...dashboard, standing: { stars: 0, tier: "NONE", position: null, players: null } });
    expect((await screen.findByTestId("stars-badge")).textContent).toBe("no stars yet");
    expect(screen.queryByTestId("home-ranking")).toBeNull();
  });

  it("stars with the tier, the position with the 7-day arrow (up when the number fell)", async () => {
    renderHome({
      ...dashboard,
      standing: { stars: 4, tier: "CONTINENTAL", sevenDayAverage: 120_000, gameDay: "2066-09-11", position: 3, players: 120, positions: [{ gameDay: "2066-09-05", position: 9 }, { gameDay: "2066-09-11", position: 3 }] }
    });
    const badge = await screen.findByTestId("stars-badge");
    expect(badge.textContent).toContain("★ 4");
    expect(badge.textContent).toContain("Continental");
    expect(screen.getByTestId("home-ranking").textContent).toContain("3rd of 120");
    const trend = screen.getByTestId("home-trend");
    expect(trend.dataset.direction).toBe("up");
    expect(trend.textContent).toBe("▲ 6");
    expect(screen.getByRole("link", { name: "Standing: 4 stars, Continental tier. Ranking: 3rd of 120, up 6 places over 7 days" })).toBeTruthy();
  });

  it("no arrow without a previous position", async () => {
    renderHome({ ...dashboard, standing: { stars: 1, tier: "REGIONAL", position: 5, players: 8, positions: [{ gameDay: "2066-09-11", position: 5 }] } });
    expect((await screen.findByTestId("home-ranking")).textContent).toBe("5th of 8");
    expect(screen.queryByTestId("home-trend")).toBeNull();
  });

  it("the 7-day strip: structural profit bars, a null day missing, flown profit as markers, text alternative", async () => {
    renderHome({ ...dashboard, operations: { ...operations, lastSevenDays: days } });
    const strip = await screen.findByTestId("home-strip");
    expect(strip.getAttribute("role")).toBe("img");
    expect(strip.getAttribute("aria-label")).toBe(
      "Structural profit over 3 game days: 2066-09-05 +12,000 cash (flown +15,000); 2066-09-06 no result (flown −2,000); 2066-09-07 −5,000 cash (flown +20,000)."
    );
    expect(screen.getByTestId("home-strip-2066-09-05").dataset.tone).toBe("gain");
    expect(screen.getByTestId("home-strip-2066-09-06").dataset.missing).toBe("true");
    expect(screen.getByTestId("home-strip-2066-09-07").dataset.tone).toBe("loss");
    expect(strip.querySelectorAll(".profit-strip__marker")).toHaveLength(3);
  });
});
