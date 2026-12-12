import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import App from "./App";
import { saveSession } from "../shared/auth/session";
import * as homeApi from "../features/home/api/homeApi";
import { HomeDashboardV1 } from "../features/home/api/homeApi";
import * as researchApi from "../features/research/api/researchApi";
import { lab, overview } from "../features/research/testing/fixtures";
import * as bankingApi from "../features/banking/api/bankingApi";
import { bank } from "../features/banking/testing/fixtures";
import * as walletApi from "../features/wallet/api/walletApi";
import { renderWithClient } from "../shared/testing/render";

/** Round 8: /research and /bank are routed and reached from the Home action dock. */
const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 3_000_000 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 2, lottery: 0, stock: 0 }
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

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.restoreAllMocks();
});

describe("App routing: research and bank", () => {
  it("goes Home → Research through the action dock, keeping the research badge", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    vi.spyOn(walletApi, "getWallet").mockResolvedValue({ playerId: "p", cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 3_000_000 });
    vi.spyOn(researchApi, "getResearchOverview").mockResolvedValue(overview());
    vi.spyOn(researchApi, "getLab").mockResolvedValue(lab());
    renderAt("/");

    const link = await screen.findByRole("link", { name: "Research, 2 new" }); // the research badge
    expect(link.getAttribute("href")).toBe("/research");
    expect(screen.getByRole("link", { name: "Bank" }).getAttribute("href")).toBe("/bank");
    fireEvent.click(link);
    expect(await screen.findByRole("heading", { name: "Research", level: 1 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/research");
  });

  it("opens /bank on a deep link", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(walletApi, "getWallet").mockResolvedValue({ playerId: "p", cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 });
    vi.spyOn(bankingApi, "listBanks").mockResolvedValue([bank()]);
    vi.spyOn(bankingApi, "listLoans").mockResolvedValue([]);
    renderAt("/bank");
    expect(await screen.findByRole("heading", { name: "Bank", level: 1 })).toBeTruthy();
    expect(await screen.findByTestId("bank-MINIBANK")).toBeTruthy();
  });
});
