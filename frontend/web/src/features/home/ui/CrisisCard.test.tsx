import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { renderWithClient } from "../../../shared/testing/render";
import * as homeApi from "../api/homeApi";
import { HomeDashboardV1 } from "../api/homeApi";
import { CRISIS_DISMISSED_KEY, CRISIS_TIPS, dismissCrisis, isCrisisDismissed, shouldShowCrisisCard } from "../model/crisis";
import { HomePage } from "./HomePage";

/** Round 11 (brief Part 3): the crisis card on Home, shown on a negative seven-day average, dismissible for the session. */
const base: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 2 },
  airline: null,
  wallet: { cash: 1, credits: 1, prestige: 0, researchPoints: 0 },
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};
const withAverage = (sevenDayAverage: number | null | undefined): HomeDashboardV1 => ({ ...base, standing: { stars: 1, tier: "LOCAL", sevenDayAverage, gameDay: "2066-09-11" } });

function renderHome(data: HomeDashboardV1) {
  vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(data);
  return renderWithClient(
    <MemoryRouter>
      <HomePage onLogout={() => {}} />
    </MemoryRouter>
  );
}

beforeEach(() => sessionStorage.clear());
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  sessionStorage.clear();
});

describe("shouldShowCrisisCard", () => {
  it("only for a negative seven-day average", () => {
    expect(shouldShowCrisisCard(withAverage(-1))).toBe(true);
    expect(shouldShowCrisisCard(withAverage(-25_000))).toBe(true);
    expect(shouldShowCrisisCard(withAverage(0))).toBe(false);
    expect(shouldShowCrisisCard(withAverage(12_000))).toBe(false);
    expect(shouldShowCrisisCard(withAverage(null))).toBe(false);
    expect(shouldShowCrisisCard(withAverage(undefined))).toBe(false);
    expect(shouldShowCrisisCard({ standing: null })).toBe(false);
    expect(shouldShowCrisisCard({})).toBe(false);
  });

  it("has three to five tips, each linking to one of our pages", () => {
    expect(CRISIS_TIPS.length).toBeGreaterThanOrEqual(3);
    expect(CRISIS_TIPS.length).toBeLessThanOrEqual(5);
    expect(CRISIS_TIPS.map((t) => t.to)).toEqual(["/operations", "/bank", "/staff", "/research", "/services"]);
  });
});

describe("crisis dismissal storage", () => {
  it("remembers the dismissal in sessionStorage", () => {
    expect(isCrisisDismissed()).toBe(false);
    dismissCrisis();
    expect(sessionStorage.getItem(CRISIS_DISMISSED_KEY)).toBe("1");
    expect(isCrisisDismissed()).toBe(true);
  });

  it("survives a storage that throws", () => {
    const broken = {
      getItem: () => {
        throw new Error("blocked");
      },
      setItem: () => {
        throw new Error("blocked");
      }
    };
    expect(isCrisisDismissed(broken)).toBe(false);
    expect(() => dismissCrisis(broken)).not.toThrow();
    expect(isCrisisDismissed(null)).toBe(false);
  });
});

describe("HomePage: crisis card", () => {
  it("is shown on a negative average with the loss per day and five links", async () => {
    renderHome(withAverage(-4_100));
    const card = await screen.findByTestId("crisis-card");
    expect(within(card).getByRole("heading", { name: "Your airline is losing money" })).toBeTruthy();
    expect(card.textContent).toContain("you lost 4,100 cash a day on average");
    const links = within(card).getAllByRole("link");
    expect(links.map((l) => l.getAttribute("href"))).toEqual(["/operations", "/bank", "/staff", "/research", "/services"]);
  });

  it("is hidden on a positive, zero or missing average", async () => {
    for (const average of [5_000, 0, null]) {
      renderHome(withAverage(average));
      await screen.findByTestId("stars-badge");
      expect(screen.queryByTestId("crisis-card")).toBeNull();
      cleanup();
      vi.restoreAllMocks();
    }
    renderHome(base);
    await screen.findByTestId("stars-badge");
    expect(screen.queryByTestId("crisis-card")).toBeNull();
  });

  it("is dismissed for the session with a labelled button, and stays dismissed on the next visit", async () => {
    renderHome(withAverage(-4_100));
    const card = await screen.findByTestId("crisis-card");
    fireEvent.click(within(card).getByRole("button", { name: "Dismiss the advice for this session" }));
    expect(screen.queryByTestId("crisis-card")).toBeNull();
    cleanup();
    vi.restoreAllMocks();
    renderHome(withAverage(-4_100));
    await screen.findByTestId("stars-badge");
    expect(screen.queryByTestId("crisis-card")).toBeNull();
  });
});
