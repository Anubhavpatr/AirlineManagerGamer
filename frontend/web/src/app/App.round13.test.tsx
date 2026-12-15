import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import App from "./App";
import { saveSession } from "../shared/auth/session";
import * as cargoApi from "../features/cargo/api/cargoApi";
import { cargo } from "../features/cargo/testing/fixtures";
import * as homeApi from "../features/home/api/homeApi";
import { renderWithClient } from "../shared/testing/render";

function CurrentPath() {
  return <div data-testid="path">{useLocation().pathname}</div>;
}

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.restoreAllMocks();
});

/** Round 13: /cargo is routed and reached from the Home action dock. */
describe("App routing: cargo", () => {
  it("goes Home → Cargo through the action dock", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({
      player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
      airline: null,
      wallet: { cash: 5_000_000, credits: 100, prestige: 0, researchPoints: 0 },
      gameTime: null,
      routes: [],
      badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
    });
    vi.spyOn(cargoApi, "getCargo").mockResolvedValue(cargo({ unlocked: false }));
    renderWithClient(
      <MemoryRouter initialEntries={["/"]}>
        <App />
        <CurrentPath />
      </MemoryRouter>
    );
    fireEvent.click(await screen.findByRole("link", { name: "Cargo" }));
    expect(await screen.findByRole("heading", { name: "Cargo", level: 1 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/cargo");
    expect(await screen.findByTestId("cargo-locked")).toBeTruthy();
  });
});
