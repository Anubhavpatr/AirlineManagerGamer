import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import App from "./App";
import { saveSession } from "../shared/auth/session";
import * as homeApi from "../features/home/api/homeApi";
import { HomeDashboardV1 } from "../features/home/api/homeApi";
import * as servicesApi from "../features/services/api/servicesApi";
import { catalogue, services } from "../features/services/testing/fixtures";
import { renderWithClient } from "../shared/testing/render";

/** Round 11: /services is routed and reached from the Home action dock. */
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

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.restoreAllMocks();
});

describe("App routing: services", () => {
  it("goes Home → Services through the action dock", async () => {
    saveSession({ token: "jwt", username: "pilot1" });
    vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(dashboard);
    vi.spyOn(servicesApi, "getServices").mockResolvedValue(services());
    vi.spyOn(servicesApi, "getServiceCatalogue").mockResolvedValue(catalogue());
    renderAt("/");
    fireEvent.click(await screen.findByRole("link", { name: "Services" }));
    expect(await screen.findByRole("heading", { name: "Services", level: 1 })).toBeTruthy();
    expect(screen.getByTestId("path").textContent).toBe("/services");
    expect(await screen.findByTestId("service-LOUNGES")).toBeTruthy();
  });
});
