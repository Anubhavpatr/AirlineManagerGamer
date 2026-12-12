import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, screen, within } from "@testing-library/react";
import { renderWithClient } from "../../../shared/testing/render";
import { MemoryRouter } from "react-router-dom";
import { HomePage } from "./HomePage";
import * as homeApi from "../api/homeApi";
import { HomeDashboardV1 } from "../api/homeApi";

const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 2 },
  airline: null,
  wallet: { cash: 51_003_523, credits: 1, prestige: 2_800, researchPoints: 26_200_000 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("HomePage", () => {
  it("renders the player, balances and placeholders for sections without a source", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);

    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    expect(await screen.findByTestId("player-name")).toHaveProperty("textContent", "pilot1");
    expect(screen.getByTestId("counter-cash").textContent).toBe("51,003,523");
    expect(screen.getByTestId("counter-research points").textContent).toBe("26,200,000");
    expect(screen.getByText("No airline yet")).toBeTruthy();
    expect(screen.getByText("No routes yet")).toBeTruthy();
    expect(screen.getByLabelText("Game time").textContent).toContain("not started");
    expect(screen.getByRole("link", { name: "Fleet" }).getAttribute("href")).toBe("/fleet");
    expect(screen.queryByText(/idle/)).toBeNull();
    expect(screen.getByRole("link", { name: "Network" }).getAttribute("href")).toBe("/network");
    expect(screen.getByRole("link", { name: "Operations" }).getAttribute("href")).toBe("/operations");
    expect(screen.queryByTestId("daily-profit")).toBeNull(); // no operations block yet
  });

  it("shows the daily profit chip from the operations block (round 7)", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({
      ...dashboard,
      operations: { gameDay: "2066-09-11", revenue: 0, costs: 3_000, profit: -3_000, unpaid: true }
    });
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );
    const chip = await screen.findByTestId("daily-profit");
    expect(chip.textContent).toContain("−3,000");
    expect(chip.textContent).toContain("Unpaid");
  });

  it("links the player badge to the profile and shows its rank as stars", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    const link = (await screen.findByTestId("player-name")).closest("a")!;
    expect(link.getAttribute("href")).toBe("/profile");
    expect(screen.getByRole("img", { name: "Rank 2" })).toBeTruthy();
  });

  it("shows a just-saved profile while the read model still has the old one", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} recentProfile={{ displayName: "Sky Captain", avatarUrl: null }} />
      </MemoryRouter>
    );

    expect((await screen.findByTestId("player-name")).textContent).toBe("Sky Captain");
  });

  it("shows no fleet count while the read model has no fleet (null or missing field)", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, fleet: null });
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    const fleet = await screen.findByRole("link", { name: "Fleet" });
    expect(fleet.getAttribute("href")).toBe("/fleet");
    expect(fleet.textContent).toBe("✈Fleet");
  });

  it("shows the fleet count and idle aircraft on the Fleet link", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, fleet: { aircraft: 3, unassigned: 1 } });
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    const fleet = await screen.findByRole("link", { name: "Fleet, 3 aircraft, 1 unassigned" });
    expect(fleet.getAttribute("href")).toBe("/fleet");
    expect(within(fleet).getByText("3 · 1 idle")).toBeTruthy();
  });

  it("shows only the aircraft count when every aircraft is assigned", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, fleet: { aircraft: 2, unassigned: 0 } });
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    const fleet = await screen.findByRole("link", { name: "Fleet, 2 aircraft" });
    expect(within(fleet).getByText("2")).toBeTruthy();
  });

  it("shows aircraft on order on the Fleet link (round 6), and hides the part at 0", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, fleet: { aircraft: 3, unassigned: 1, onOrder: 2 } });
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    const fleet = await screen.findByRole("link", { name: "Fleet, 3 aircraft, 1 unassigned, 2 on order" });
    expect(within(fleet).getByText("3 · 1 idle · 2 on order")).toBeTruthy();
  });

  it("hides the on-order part when it is 0", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, fleet: { aircraft: 2, unassigned: 0, onOrder: 0 } });
    renderWithClient(
      <MemoryRouter>
        <HomePage onLogout={() => {}} />
      </MemoryRouter>
    );

    const fleet = await screen.findByRole("link", { name: "Fleet, 2 aircraft" });
    expect(within(fleet).getByText("2")).toBeTruthy();
  });

  describe("first hub call to action", () => {
    async function renderWith(extra: Partial<HomeDashboardV1>) {
      vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({ ...dashboard, ...extra });
      renderWithClient(
        <MemoryRouter>
          <HomePage onLogout={() => {}} />
        </MemoryRouter>
      );
      await screen.findByTestId("player-name");
    }

    it("invites the player to choose a free first hub when hubs is an empty list", async () => {
      await renderWith({ hubs: [] });
      const cta = screen.getByRole("complementary", { name: "Start your airline" });
      expect(within(cta).getByRole("link", { name: "Choose your first hub (free)" }).getAttribute("href")).toBe("/hubs");
    });

    it("shows nothing when hubs is missing (unknown)", async () => {
      await renderWith({});
      expect(screen.queryByText("Choose your first hub (free)")).toBeNull();
    });

    it("shows nothing once the player has a hub", async () => {
      await renderWith({ hubs: [{ hubId: "h-1", iata: "DXB", latitude: 25.25, longitude: 55.36 }] });
      expect(screen.queryByText("Choose your first hub (free)")).toBeNull();
    });

    it("links to /hubs from the action dock", async () => {
      await renderWith({});
      expect(screen.getByRole("link", { name: "Hubs" }).getAttribute("href")).toBe("/hubs");
    });
  });
});

