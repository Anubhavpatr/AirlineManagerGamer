import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { HomePage } from "./HomePage";
import * as homeApi from "../api/homeApi";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("HomePage", () => {
  it("renders the player, balances and placeholders for sections without a source", async () => {
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({
      player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 2 },
      airline: null,
      wallet: { cash: 51_003_523, credits: 1, prestige: 2_800, researchPoints: 26_200_000 },
      gameTime: null,
      routes: [],
      badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
    });

    render(<HomePage onLogout={() => {}} />);

    expect(await screen.findByTestId("player-name")).toHaveProperty("textContent", "pilot1");
    expect(screen.getByTestId("counter-cash").textContent).toBe("51,003,523");
    expect(screen.getByTestId("counter-research points").textContent).toBe("26,200,000");
    expect(screen.getByText("No airline yet")).toBeTruthy();
    expect(screen.getByText("No routes yet")).toBeTruthy();
    expect(screen.getByLabelText("Game time").textContent).toContain("not started");
    expect((screen.getByText("Fleet").closest("button") as HTMLButtonElement).disabled).toBe(true);
  });
});
